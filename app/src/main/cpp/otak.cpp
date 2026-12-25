// Jembatan antara aplikasi dan llama.cpp: memuat model dari dalam berkas APK, membaca pertanyaan, dan menulis jawaban sepotong demi sepotong.
// Semuanya di HP: berkas ini tidak membuka sambungan apa pun. Dipanggil dari OtakNative.kt, selalu di proses terpisah (":otak").
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <dlfcn.h>
#include <functional>
#include <string>
#include <unistd.h>
#include <vector>

#include "ggml-backend.h"
#include "ggml.h"
#include "llama.h"

#ifdef __ANDROID__
#include <android/log.h>
#define CATAT(...) __android_log_print(ANDROID_LOG_INFO, "MV-Otak", __VA_ARGS__)
#else
#define CATAT(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
#endif

namespace {

using kelompok_baru = ggml_threadpool_t (*)(ggml_threadpool_params *);
using kelompok_buang = void (*)(ggml_threadpool_t);

/** Fungsi mesin hitungnya; dicari lewat namanya karena mesinnya baru dipilih saat aplikasi berjalan. */
template <typename T> T fungsi(const char * name) {
    ggml_backend_dev_t cpu = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
    return cpu ? reinterpret_cast<T>(ggml_backend_reg_get_proc_address(ggml_backend_dev_backend_reg(cpu), name)) : nullptr;
}

struct Otak {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    ggml_threadpool_t workers = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_batch_ext * batch = nullptr;
    // Token yang sudah ada di ingatan model; awalan yang sama tidak dibaca ulang.
    std::vector<llama_token> seen;
    std::atomic<bool> stop{false};

    ~Otak() {
        if (batch) llama_batch_ext_free(batch);
        if (ctx) llama_free(ctx);
        if (workers) if (auto buang = fungsi<kelompok_buang>("ggml_threadpool_free")) buang(workers);
        if (model) llama_model_free(model);
    }
};

// Kenapa penulisan berhenti; sama dengan OtakNative.Berhenti di Kotlin.
enum Alasan { SELESAI = 0, PENUH = 1, DIHENTIKAN = 2, TERLALU_PANJANG = -2, GAGAL = -1 };

bool harus_berhenti(void * data) { return static_cast<Otak *>(data)->stop.load(std::memory_order_relaxed); }

void catatan(ggml_log_level level, const char * text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) CATAT("%s", text);
}

/**
 * Membaca token mulai [from]; true bila berhasil. Hanya token terakhir yang nilainya diperlukan. [beat] dipanggil di antara bagiannya, supaya aplikasinya
 * tahu mesinnya masih bekerja walau HP-nya lambat; false = berhenti.
 */
bool baca(Otak & o, const std::vector<llama_token> & tokens, size_t from, const std::function<bool()> & beat = {}) {
    const size_t part = llama_n_batch(o.ctx);
    for (size_t at = from; at < tokens.size(); at += part) {
        const size_t end = std::min(at + part, tokens.size());
        llama_batch_ext_clear(o.batch);
        for (size_t i = at; i < end; i++) {
            const int32_t idx = llama_batch_ext_add_token(o.batch, 0, tokens[i]);
            const llama_pos pos = static_cast<llama_pos>(i);
            if (idx < 0 || !llama_batch_ext_set_pos(o.batch, idx, &pos)) return false;
            llama_batch_ext_set_output_logits(o.batch, idx, i + 1 == tokens.size());
        }
        if (o.stop.load() || llama_process(o.ctx, LLAMA_PROCESS_TYPE_DECODE, o.batch) != 0) return false;
        o.seen.assign(tokens.begin(), tokens.begin() + end);
        if (beat && end < tokens.size() && !beat()) {
            o.stop.store(true);
            return false;
        }
    }
    return true;
}

/** Panjang bagian depan yang hurufnya sudah utuh; satu huruf atau emoji bisa terbagi ke beberapa token. */
size_t utuh(const std::string & s) {
    size_t i = s.size();
    size_t back = 0;
    while (i > 0 && back < 4) {
        const unsigned char c = s[--i];
        back++;
        if ((c & 0xC0) == 0x80) continue;
        const size_t need = c < 0x80 ? 1 : (c >> 5) == 6 ? 2 : (c >> 4) == 14 ? 3 : (c >> 3) == 30 ? 4 : 1;
        return need > back ? i : s.size();
    }
    return s.size();
}

int64_t kini() { return llama_time_us() / 1000; }

/**
 * Beberapa versi mesin hitungnya ikut di aplikasi, satu per generasi prosesor; yang paling cocok dengan HP ini yang dipakai. Letaknya diberikan satu per
 * satu dari aplikasi, karena prosesnya terkurung dan tidak perlu melihat isi folder mana pun.
 */
bool pilih_mesin(const std::vector<std::string> & files) {
    int best = 0;
    std::string chosen;
    for (const auto & f : files) {
        void * lib = dlopen(f.c_str(), RTLD_NOW | RTLD_LOCAL);
        if (!lib) {
            CATAT("mesin tidak bisa dibuka: %s", dlerror());
            continue;
        }
        const auto score = reinterpret_cast<int (*)()>(dlsym(lib, "ggml_backend_score"));
        const int s = score ? score() : 0;
        dlclose(lib);
        if (s > best) {
            best = s;
            chosen = f;
        }
    }
    if (chosen.empty()) return false;
    CATAT("mesin: %s", chosen.substr(chosen.find_last_of('/') + 1).c_str());
    return ggml_backend_load(chosen.c_str()) != nullptr;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL Java_com_messagevault_app_otak_OtakNative_load(
    JNIEnv * env, jobject, jint fd, jlong offset, jobjectArray engines, jint context, jint threads, jintArray cores, jboolean repack) {
    llama_log_set(catatan, nullptr);
    if (ggml_backend_reg_count() == 0) {
        std::vector<std::string> files;
        for (jsize i = 0; i < env->GetArrayLength(engines); i++) {
            const auto item = static_cast<jstring>(env->GetObjectArrayElement(engines, i));
            const char * path = env->GetStringUTFChars(item, nullptr);
            files.emplace_back(path);
            env->ReleaseStringUTFChars(item, path);
            env->DeleteLocalRef(item);
        }
        if (!pilih_mesin(files)) return 0;
    }
    llama_backend_init();
    FILE * file = fdopen(dup(fd), "rb");
    if (!file) return 0;
    auto o = new Otak();
    try {
        // Modelnya dipetakan langsung dari APK, jadi tidak disalin ke penyimpanan dan tidak menghabiskan memori yang tidak terpakai.
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.load_mode = LLAMA_LOAD_MODE_MMAP;
        mp.lazy_mode = LLAMA_LAZY_MODE_ON;
        mp.use_extra_bufts = repack;
        if (fseeko(file, static_cast<off_t>(offset), SEEK_SET) == 0) o->model = llama_model_load_from_file_ptr(file, mp);
        if (o->model) {
            llama_context_params cp = llama_context_default_params();
            cp.n_ctx = context;
            cp.n_batch = 256;
            cp.n_ubatch = 256;
            cp.n_threads = threads;
            cp.n_threads_batch = threads;
            cp.swa_full = true;  // supaya awalan percakapan bisa dipakai lagi
            cp.no_perf = true;
            cp.abort_callback = harus_berhenti;
            cp.abort_callback_data = o;
            o->ctx = llama_init_from_model(o->model, cp);
        }
        // Utasnya tetap, dan hanya di inti prosesor yang kencang: inti yang hemat daya membuat semuanya menunggu.
        const auto buat = fungsi<kelompok_baru>("ggml_threadpool_new");
        if (o->ctx && buat) {
            ggml_threadpool_params tp;
            ggml_threadpool_params_init(&tp, threads);
            std::vector<jint> list(env->GetArrayLength(cores));
            if (!list.empty()) env->GetIntArrayRegion(cores, 0, static_cast<jsize>(list.size()), list.data());
            for (const jint c : list) if (c >= 0 && c < GGML_MAX_N_THREADS) tp.cpumask[c] = true;
            o->workers = buat(&tp);
            if (o->workers) llama_attach_threadpool(o->ctx, o->workers, o->workers);
        }
    } catch (const std::exception & e) {
        CATAT("gagal memuat: %s", e.what());
    }
    fclose(file);
    if (!o->ctx) {
        delete o;
        return 0;
    }
    o->vocab = llama_model_get_vocab(o->model);
    o->batch = llama_batch_ext_init(o->ctx);
    return reinterpret_cast<jlong>(o);
}

/** Hasilnya {alasan, token soal, token yang dipakai lagi, milidetik membaca, token jawaban, milidetik menulis}. */
extern "C" JNIEXPORT jintArray JNICALL Java_com_messagevault_app_otak_OtakNative_generate(
    JNIEnv * env, jobject, jlong handle, jbyteArray prompt, jint limit, jfloat temperature, jfloat top_p, jint seed, jobject sink) {
    Otak & o = *reinterpret_cast<Otak *>(handle);
    jint result[6] = {GAGAL, 0, 0, 0, 0, 0};
    const auto done = [&]() {
        jintArray a = env->NewIntArray(6);
        env->SetIntArrayRegion(a, 0, 6, result);
        return a;
    };
    std::string text(env->GetArrayLength(prompt), 0);
    env->GetByteArrayRegion(prompt, 0, static_cast<jsize>(text.size()), reinterpret_cast<jbyte *>(&text[0]));
    std::vector<llama_token> tokens(text.size() + 8);
    const int32_t n = llama_tokenize(o.vocab, text.data(), static_cast<int32_t>(text.size()), tokens.data(), static_cast<int32_t>(tokens.size()), false, true);
    if (n <= 0) return done();
    tokens.resize(n);
    result[1] = n;
    if (static_cast<uint32_t>(n + limit) > llama_n_ctx(o.ctx)) {
        result[0] = TERLALU_PANJANG;
        return done();
    }
    const jmethodID give = env->GetMethodID(env->GetObjectClass(sink), "text", "([B)Z");
    o.stop.store(false);
    try {
        const int64_t t0 = kini();
        size_t same = 0;
        while (same < o.seen.size() && same + 1 < tokens.size() && o.seen[same] == tokens[same]) same++;
        if (!llama_memory_seq_rm(llama_get_memory(o.ctx), 0, static_cast<llama_pos>(same), -1)) {
            llama_memory_clear(llama_get_memory(o.ctx), false);
            same = 0;
        }
        o.seen.resize(same);
        result[2] = static_cast<jint>(same);
        const bool read = baca(o, tokens, same, [&]() {
            const jbyteArray none = env->NewByteArray(0);
            const jboolean more = env->CallBooleanMethod(sink, give, none);
            env->DeleteLocalRef(none);
            return !env->ExceptionCheck() && more;
        });
        result[3] = static_cast<jint>(kini() - t0);
        if (!read) {
            result[0] = o.stop.load() ? DIHENTIKAN : GAGAL;
            return done();
        }
        llama_sampler * chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (temperature <= 0) {
            llama_sampler_chain_add(chain, llama_sampler_init_greedy());
        } else {
            llama_sampler_chain_add(chain, llama_sampler_init_top_k(64));
            llama_sampler_chain_add(chain, llama_sampler_init_top_p(top_p, 1));
            llama_sampler_chain_add(chain, llama_sampler_init_temp(temperature));
            llama_sampler_chain_add(chain, llama_sampler_init_dist(static_cast<uint32_t>(seed)));
        }
        const int64_t t1 = kini();
        std::string pending;
        result[0] = PENUH;
        for (int i = 0; i < limit; i++) {
            const llama_token id = llama_sampler_sample(chain, o.ctx, -1);
            if (llama_vocab_is_eog(o.vocab, id)) {
                result[0] = SELESAI;
                break;
            }
            result[4]++;
            char piece[256];
            const int32_t size = llama_token_to_piece(o.vocab, id, piece, sizeof(piece), 0, false);
            if (size > 0) pending.append(piece, size);
            const size_t whole = utuh(pending);
            if (whole > 0) {
                jbyteArray bytes = env->NewByteArray(static_cast<jsize>(whole));
                env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(whole), reinterpret_cast<const jbyte *>(pending.data()));
                const jboolean more = env->CallBooleanMethod(sink, give, bytes);
                env->DeleteLocalRef(bytes);
                pending.erase(0, whole);
                if (env->ExceptionCheck() || !more) {
                    result[0] = DIHENTIKAN;
                    break;
                }
            }
            std::vector<llama_token> next = o.seen;
            next.push_back(id);
            if (!baca(o, next, next.size() - 1)) {
                result[0] = o.stop.load() ? DIHENTIKAN : GAGAL;
                break;
            }
        }
        result[5] = static_cast<jint>(kini() - t1);
        llama_sampler_free(chain);
    } catch (const std::exception & e) {
        CATAT("gagal menjawab: %s", e.what());
        llama_memory_clear(llama_get_memory(o.ctx), false);
        o.seen.clear();
        result[0] = GAGAL;
    }
    return done();
}

/** Boleh dipanggil dari utas lain selagi [generate] berjalan. */
extern "C" JNIEXPORT void JNICALL Java_com_messagevault_app_otak_OtakNative_stop(JNIEnv *, jobject, jlong handle) { reinterpret_cast<Otak *>(handle)->stop.store(true); }

extern "C" JNIEXPORT void JNICALL Java_com_messagevault_app_otak_OtakNative_free(JNIEnv *, jobject, jlong handle) { delete reinterpret_cast<Otak *>(handle); }

extern "C" JNIEXPORT jstring JNICALL Java_com_messagevault_app_otak_OtakNative_describe(JNIEnv * env, jobject, jlong handle) {
    const Otak & o = *reinterpret_cast<Otak *>(handle);
    char name[128] = {0};
    llama_model_desc(o.model, name, sizeof(name));
    std::string s = std::string(name) + " | " + std::to_string(llama_vocab_n_tokens(o.vocab)) + " token | ";
    for (size_t i = 0; i < ggml_backend_dev_count(); i++) s += std::string(ggml_backend_dev_name(ggml_backend_dev_get(i))) + " ";
    s += "| " + std::string(llama_print_system_info());
    return env->NewStringUTF(s.c_str());
}
