// Jembatan antara aplikasi dan llama.cpp: memuat model dari dalam berkas APK, membaca pertanyaan, dan menulis jawaban sepotong demi sepotong.
// Semuanya di HP: berkas ini tidak membuka sambungan apa pun. Dipanggil dari OtakNative.kt, selalu di proses terpisah (":otak").
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cstdio>
#include <cstring>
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

/** Beberapa inti prosesor yang bekerja bersama: [threads] utas di inti-inti [cores]; kosong = biarkan Android memilih. */
struct Susunan {
    int threads = 0;
    std::vector<int> cores;
    bool operator==(const Susunan & s) const { return threads == s.threads && cores == s.cores; }
};

struct Otak {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    // Kelompok utas yang pernah dipakai. Mesinnya masih menyebut kelompok yang lama saat berganti, jadi semuanya baru dilepas di akhir; yang tidak dipakai tidur.
    std::vector<std::pair<Susunan, ggml_threadpool_t>> pools;
    const llama_vocab * vocab = nullptr;
    llama_batch_ext * batch = nullptr;
    // Token yang sudah ada di ingatan model; awalan yang sama tidak dibaca ulang.
    std::vector<llama_token> seen;
    std::atomic<bool> stop{false};

    ~Otak() {
        if (batch) llama_batch_ext_free(batch);
        if (ctx) llama_free(ctx);
        if (auto buang = fungsi<kelompok_buang>("ggml_threadpool_free")) for (const auto & p : pools) buang(p.second);
        if (model) llama_model_free(model);
    }
};

// Kenapa penulisan berhenti; sama dengan OtakNative.Berhenti di Kotlin.
enum Alasan { SELESAI = 0, PENUH = 1, DIHENTIKAN = 2, TERLALU_PANJANG = -2, GAGAL = -1 };

/** Banyaknya token yang dibaca sekali jalan. Di HP yang lambat satu bagian makan waktu puluhan detik, dan di antaranya aplikasinya diberi kabar. */
constexpr uint32_t BAGIAN = 128;

/** Banyaknya token yang ditulis untuk mencoba satu susunan utas; yang pertama tidak dinilai. */
constexpr int COBA = 4;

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

ggml_threadpool_t kelompok(Otak & o, const Susunan & s) {
    for (const auto & p : o.pools) if (p.first == s) return p.second;
    const auto buat = fungsi<kelompok_baru>("ggml_threadpool_new");
    if (!buat) return nullptr;
    ggml_threadpool_params tp;
    ggml_threadpool_params_init(&tp, s.threads);
    for (const int c : s.cores) if (c >= 0 && c < GGML_MAX_N_THREADS) tp.cpumask[c] = true;
    ggml_threadpool_t pool = buat(&tp);
    if (pool) o.pools.emplace_back(s, pool);
    return pool;
}

/** Utasnya tetap, dan hanya di inti yang disebut: [w] untuk menulis (satu token sekali jalan), [r] untuk membaca (banyak sekaligus). */
void pakai(Otak & o, const Susunan & w, const Susunan & r) {
    ggml_threadpool_t writers = kelompok(o, w);
    ggml_threadpool_t readers = kelompok(o, r);
    if (writers && readers) llama_attach_threadpool(o.ctx, writers, readers);
    llama_set_n_threads(o.ctx, w.threads, r.threads);
}

/** Satu susunan per baris: {banyak utas, banyak inti, inti ...}. */
std::vector<Susunan> uraikan(JNIEnv * env, jintArray list) {
    std::vector<jint> raw(env->GetArrayLength(list));
    if (!raw.empty()) env->GetIntArrayRegion(list, 0, static_cast<jsize>(raw.size()), raw.data());
    std::vector<Susunan> out;
    for (size_t i = 0; i + 1 < raw.size();) {
        Susunan s;
        s.threads = raw[i++];
        for (int n = raw[i++]; n > 0 && i < raw.size(); n--) s.cores.push_back(raw[i++]);
        if (s.threads > 0) out.push_back(s);
    }
    return out;
}

// Ingatan yang disimpan: tanda, banyak token, panjang isi, sidik isi, lalu token dan isinya. Tandanya ditulis paling akhir, jadi yang terpotong tidak dipakai.
constexpr uint64_t TANDA = 0x314E415441474E49ull;  // "INGATAN1"
struct Kepala {
    uint64_t tanda, token, panjang, sidik;
};

uint64_t sidik(const uint8_t * p, size_t n) {
    uint64_t h = 1469598103934665603ull;
    size_t i = 0;
    for (; i + 8 <= n; i += 8) {
        uint64_t v;
        memcpy(&v, p + i, 8);
        h = (h ^ v) * 1099511628211ull;
        h ^= h >> 29;
    }
    for (; i < n; i++) h = (h ^ p[i]) * 1099511628211ull;
    return h;
}

bool tulis(int fd, const void * data, size_t n, off_t at) {
    const auto * p = static_cast<const uint8_t *>(data);
    while (n > 0) {
        const ssize_t w = pwrite(fd, p, n, at);
        if (w < 0 && errno == EINTR) continue;
        if (w <= 0) return false;
        p += w; at += w; n -= static_cast<size_t>(w);
    }
    return true;
}

bool ambil(int fd, void * data, size_t n, off_t at) {
    auto * p = static_cast<uint8_t *>(data);
    while (n > 0) {
        const ssize_t r = pread(fd, p, n, at);
        if (r < 0 && errno == EINTR) continue;
        if (r <= 0) return false;
        p += r; at += r; n -= static_cast<size_t>(r);
    }
    return true;
}

/** Menyimpan yang sudah dibaca model ke berkas [fd], supaya tidak dibaca ulang saat dimuat lagi. */
bool simpan(Otak & o, int fd) {
    std::vector<uint8_t> isi(llama_state_seq_get_size(o.ctx, 0));
    const size_t n = llama_state_seq_get_data(o.ctx, isi.data(), isi.size(), 0);
    if (n == 0 || o.seen.empty()) return false;
    const Kepala k = {TANDA, o.seen.size(), n, sidik(isi.data(), n)};
    const Kepala kosong = {0, 0, 0, 0};
    const size_t token = o.seen.size() * sizeof(llama_token);
    return ftruncate(fd, 0) == 0 && tulis(fd, &kosong, sizeof(kosong), 0) && tulis(fd, o.seen.data(), token, sizeof(k)) &&
        tulis(fd, isi.data(), n, static_cast<off_t>(sizeof(k) + token)) && fsync(fd) == 0 && tulis(fd, &k, sizeof(k), 0) && fsync(fd) == 0;
}

/** Memakai lagi ingatan di berkas [fd] bila tokennya persis [tokens]. */
bool pulihkan(Otak & o, int fd, const std::vector<llama_token> & tokens) {
    Kepala k;
    const off_t size = lseek(fd, 0, SEEK_END);
    if (size < static_cast<off_t>(sizeof(k)) || !ambil(fd, &k, sizeof(k), 0) || k.tanda != TANDA || k.token != tokens.size()) return false;
    const size_t token = tokens.size() * sizeof(llama_token);
    if (static_cast<uint64_t>(size) != sizeof(k) + token + k.panjang) return false;
    std::vector<llama_token> lama(tokens.size());
    if (!ambil(fd, lama.data(), token, sizeof(k)) || lama != tokens) return false;
    std::vector<uint8_t> isi(k.panjang);
    if (!ambil(fd, isi.data(), isi.size(), static_cast<off_t>(sizeof(k) + token)) || sidik(isi.data(), isi.size()) != k.sidik) return false;
    llama_memory_clear(llama_get_memory(o.ctx), false);
    if (llama_state_seq_set_data(o.ctx, isi.data(), isi.size(), 0) == 0) {
        llama_memory_clear(llama_get_memory(o.ctx), true);
        return false;
    }
    o.seen = tokens;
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
    JNIEnv * env, jobject, jint fd, jlong offset, jobjectArray engines, jint context, jintArray workers, jboolean repack) {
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
    const std::vector<Susunan> team = uraikan(env, workers);  // menulis, membaca
    const int threads = team.empty() ? 2 : team.front().threads;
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
            cp.n_batch = BAGIAN;
            cp.n_ubatch = BAGIAN;
            cp.n_threads = threads;
            cp.n_threads_batch = threads;
            cp.swa_full = true;  // supaya awalan percakapan bisa dipakai lagi
            cp.no_perf = true;
            cp.abort_callback = harus_berhenti;
            cp.abort_callback_data = o;
            o->ctx = llama_init_from_model(o->model, cp);
        }
        if (o->ctx && !team.empty()) pakai(*o, team.front(), team.back());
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

/**
 * Membaca bagian soal yang selalu sama. Yang sudah pernah dibaca diambil dari berkas [state] (-1 = tidak disimpan). Bila [workers] berisi beberapa susunan,
 * masing-masing dicoba, lalu yang paling kencang di HP ini yang dipakai seterusnya. [sink] diberi kabar di antara bagiannya.
 *
 * Hasilnya {alasan, token, 1 bila diambil dari berkas, milidetik, susunan untuk menulis, susunan untuk membaca}.
 */
extern "C" JNIEXPORT jintArray JNICALL Java_com_messagevault_app_otak_OtakNative_prime(
    JNIEnv * env, jobject, jlong handle, jbyteArray prefix, jint state, jintArray workers, jobject sink) {
    Otak & o = *reinterpret_cast<Otak *>(handle);
    jint result[6] = {GAGAL, 0, 0, 0, 0, 0};
    const auto done = [&]() {
        jintArray a = env->NewIntArray(6);
        env->SetIntArrayRegion(a, 0, 6, result);
        return a;
    };
    std::string text(env->GetArrayLength(prefix), 0);
    env->GetByteArrayRegion(prefix, 0, static_cast<jsize>(text.size()), reinterpret_cast<jbyte *>(&text[0]));
    std::vector<llama_token> tokens(text.size() + 8);
    const int32_t n = llama_tokenize(o.vocab, text.data(), static_cast<int32_t>(text.size()), tokens.data(), static_cast<int32_t>(tokens.size()), false, true);
    if (n <= 0 || static_cast<uint32_t>(n + COBA * 4) >= llama_n_ctx(o.ctx)) return done();
    tokens.resize(n);
    result[1] = n;
    const jmethodID give = env->GetMethodID(env->GetObjectClass(sink), "text", "([B)Z");
    const auto lanjut = [&]() {
        const jbyteArray none = env->NewByteArray(0);
        const jboolean more = env->CallBooleanMethod(sink, give, none);
        env->DeleteLocalRef(none);
        return !env->ExceptionCheck() && more;
    };
    const std::vector<Susunan> team = uraikan(env, workers);
    o.stop.store(false);
    const int64_t t0 = kini();
    try {
        if (state >= 0 && team.size() <= 1 && pulihkan(o, state, tokens)) {
            result[0] = SELESAI;
            result[2] = 1;
            result[3] = static_cast<jint>(kini() - t0);
            return done();
        }
        llama_memory_clear(llama_get_memory(o.ctx), false);
        o.seen.clear();
        const auto gagal = [&]() {
            result[0] = o.stop.load() ? DIHENTIKAN : GAGAL;
            return done();
        };
        size_t reader = 0;
        double fastest = 0;
        const size_t parts = (tokens.size() + BAGIAN - 1) / BAGIAN;
        for (size_t k = 0; k < parts; k++) {
            // Bagian pertama untuk pemanasan (modelnya baru dibaca dari penyimpanan), jadi tidak dinilai; yang terakhir biasanya tidak penuh.
            const bool trial = team.size() > 1 && k >= 1 && k <= team.size() && k + 1 < parts;
            if (trial) pakai(o, team[k - 1], team[k - 1]);
            const std::vector<llama_token> part(tokens.begin(), tokens.begin() + static_cast<long>(std::min((k + 1) * BAGIAN, tokens.size())));
            const int64_t t1 = llama_time_us();
            if (!baca(o, part, k * BAGIAN)) return gagal();
            if (trial) {
                const auto time = static_cast<double>(llama_time_us() - t1);
                if (k == 1 || time < fastest) {
                    fastest = time;
                    reader = k - 1;
                }
                if (k == team.size() || k + 2 >= parts) pakai(o, team[reader], team[reader]);
            }
            if (!lanjut()) {
                result[0] = DIHENTIKAN;
                return done();
            }
        }
        result[3] = static_cast<jint>(kini() - t0);
        if (state >= 0 && !simpan(o, state)) CATAT("ingatannya tidak bisa disimpan: %s", strerror(errno));
        // Menulis satu token sekali jalan lebih banyak saling menunggu daripada membaca, jadi susunan terbaiknya bisa lain.
        size_t writer = reader;
        if (team.size() > 1) {
            llama_sampler * greedy = llama_sampler_init_greedy();
            double quickest = 0;
            for (size_t k = 0; k < team.size(); k++) {
                pakai(o, team[k], team[k]);
                double time = 0;
                for (int i = 0; i < COBA; i++) {
                    std::vector<llama_token> next = o.seen;
                    next.push_back(llama_sampler_sample(greedy, o.ctx, -1));
                    const int64_t t1 = llama_time_us();
                    if (!baca(o, next, next.size() - 1)) {
                        llama_sampler_free(greedy);
                        return gagal();
                    }
                    if (i > 0) time += static_cast<double>(llama_time_us() - t1);
                }
                if (k == 0 || time < quickest) {
                    quickest = time;
                    writer = k;
                }
                if (!lanjut()) break;
            }
            llama_sampler_free(greedy);
            if (llama_memory_seq_rm(llama_get_memory(o.ctx), 0, n, -1)) o.seen.resize(n);
            else {
                llama_memory_clear(llama_get_memory(o.ctx), false);
                o.seen.clear();
            }
            pakai(o, team[writer], team[reader]);
        }
        result[0] = SELESAI;
        result[4] = static_cast<jint>(writer);
        result[5] = static_cast<jint>(reader);
    } catch (const std::exception & e) {
        CATAT("gagal menyiapkan: %s", e.what());
        llama_memory_clear(llama_get_memory(o.ctx), false);
        o.seen.clear();
        result[0] = GAGAL;
    }
    return done();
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
