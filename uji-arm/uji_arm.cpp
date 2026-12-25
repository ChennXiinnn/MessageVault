// Menjalankan mesin yang SAMA dengan yang ada di APK (bionic, arm64) di prosesor ARM sungguhan: memilih versinya menurut skornya, lalu menjawab soal.
// uji_arm <model> <folder soal> <utas> <tata-ulang 0|1> <"auto" atau potongan nama mesin> <mesin .so> ...
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dirent.h>
#include <dlfcn.h>
#include <fstream>
#include <sstream>
#include <string>
#include <algorithm>
#include <vector>
#include "ggml-backend.h"
#include "ggml.h"
#include "llama.h"

static void catatan(ggml_log_level level, const char * text, void *) { if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) fputs(text, stderr); }
static std::string isi(const std::string & p) { std::ifstream f(p, std::ios::binary); std::stringstream s; s << f.rdbuf(); return s.str(); }

int main(int argc, char ** argv) {
    if (argc < 7) return 2;
    const std::string folder = argv[2], paksa = argv[5];
    const int utas = atoi(argv[3]);
    int best = 0;
    std::string chosen;
    for (int i = 6; i < argc; i++) {
        void * lib = dlopen(argv[i], RTLD_NOW | RTLD_LOCAL);
        if (!lib) { printf("tidak bisa dibuka: %s\n", dlerror()); continue; }
        const auto score = reinterpret_cast<int (*)()>(dlsym(lib, "ggml_backend_score"));
        const int s = score ? score() : 0;
        printf("skor %3d  %s\n", s, strrchr(argv[i], '/') + 1);
        dlclose(lib);
        if (paksa != "auto" ? strstr(argv[i], paksa.c_str()) != nullptr && s > 0 : s > best) { best = s; chosen = argv[i]; }
    }
    if (chosen.empty()) { printf("TIDAK ADA MESIN YANG COCOK\n"); return 3; }
    printf("MESIN: %s\n", strrchr(chosen.c_str(), '/') + 1);
    llama_log_set(catatan, nullptr);
    if (!ggml_backend_load(chosen.c_str())) { printf("MESIN GAGAL DIMUAT\n"); return 4; }
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;
    mp.lazy_mode = LLAMA_LAZY_MODE_ON;
    mp.use_extra_bufts = atoi(argv[4]) != 0;
    const int64_t t0 = llama_time_us();
    // "berkas@letak": modelnya dibaca langsung dari dalam APK, sama seperti di aplikasi.
    std::string asal = argv[1];
    const size_t at = asal.rfind('@');
    FILE * file = fopen(asal.substr(0, at).c_str(), "rb");
    if (!file || fseeko(file, at == std::string::npos ? 0 : atoll(asal.c_str() + at + 1), SEEK_SET) != 0) { printf("BERKAS TIDAK TERBUKA\n"); return 5; }
    llama_model * model = llama_model_load_from_file_ptr(file, mp);
    if (!model) { printf("MODEL GAGAL DIMUAT\n"); return 5; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 4096; cp.n_batch = 256; cp.n_ubatch = 256; cp.n_threads = utas; cp.n_threads_batch = utas; cp.swa_full = true; cp.no_perf = true;
    llama_context * ctx = llama_init_from_model(model, cp);
    if (!ctx) { printf("KONTEKS GAGAL\n"); return 6; }
    printf("dimuat %.1f detik | %s\n", (llama_time_us() - t0) / 1e6, llama_print_system_info());
    const llama_vocab * vocab = llama_model_get_vocab(model);
    std::vector<std::string> files;
    if (DIR * d = opendir(folder.c_str())) { while (dirent * e = readdir(d)) if (strstr(e->d_name, ".soal")) files.emplace_back(e->d_name); closedir(d); }
    std::sort(files.begin(), files.end());
    long tr = 0, tw = 0; double mr = 0, mw = 0; int sama = 0;
    for (const auto & name : files) {
        const std::string text = isi(folder + "/" + name), want = isi(folder + "/" + name.substr(0, name.size() - 5) + ".x86");
        std::vector<llama_token> tok(text.size() + 8);
        const int n = llama_tokenize(vocab, text.data(), (int) text.size(), tok.data(), (int) tok.size(), false, true);
        tok.resize(n);
        llama_memory_clear(llama_get_memory(ctx), false);
        const int64_t a = llama_time_us();
        bool ok = true;
        for (int at = 0; at < n && ok; at += 256) ok = llama_decode(ctx, llama_batch_get_one(tok.data() + at, std::min(256, n - at))) == 0;
        const int64_t b = llama_time_us();
        std::string out; int w = 0;
        llama_sampler * s = llama_sampler_init_greedy();
        for (; ok && w < 120; w++) {
            llama_token id = llama_sampler_sample(s, ctx, -1);
            if (llama_vocab_is_eog(vocab, id)) break;
            char piece[256];
            const int k = llama_token_to_piece(vocab, id, piece, sizeof piece, 0, false);
            if (k > 0) out.append(piece, k);
            ok = llama_decode(ctx, llama_batch_get_one(&id, 1)) == 0;
        }
        llama_sampler_free(s);
        const int64_t c = llama_time_us();
        tr += n; mr += (b - a) / 1e3; tw += w; mw += (c - b) / 1e3;
        const bool match = out == want;
        sama += match;
        printf("--- %s %s\n  hp : %s\n", name.c_str(), !ok ? "GAGAL" : match ? "persis sama dengan komputer" : "beda", out.c_str());
        if (!match) printf("  pc : %s\n", want.c_str());
    }
    printf("RINGKASAN %s utas=%d tata-ulang=%s: membaca %.0f token/dtk, menulis %.1f token/dtk, %d dari %zu persis sama\n", strrchr(chosen.c_str(), '/') + 1, utas, argv[4], tr / mr * 1e3, tw / mw * 1e3, sama, files.size());
    return 0;
}
