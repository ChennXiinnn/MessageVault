/* Pelatih pembaca isian (BdTagger): rantai CRF, SGD, bobot akhir int8.
 * gcc -O3 -march=native -ffast-math latih_isian.c -o latih_isian -lm
 * ./latih_isian latih.bin uji.bin keluaran.bin [epoch] [laju] [l2]   (berkas .bin dibuat oleh: Alat.kt isian) */
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define DIM 32768
#define T 7
typedef struct { int n; int *label; int *from; } Kalimat; /* from[i]..from[i+1] = ciri kata ke-i di larik besar */
typedef struct { int n; Kalimat *k; int *ciri; long total; } Data;

static int baca(FILE *f) {
    unsigned char b[4];
    if (fread(b, 1, 4, f) != 4) { fprintf(stderr, "berkas terpotong\n"); exit(1); }
    return (int)((uint32_t)b[0] << 24 | b[1] << 16 | b[2] << 8 | b[3]);
}

static Data muat(const char *nama) {
    FILE *f = fopen(nama, "rb");
    if (!f) { perror(nama); exit(1); }
    static char buf[1 << 22];
    setvbuf(f, buf, _IOFBF, sizeof buf);
    Data d = {baca(f), 0, 0, 0};
    d.k = calloc(d.n, sizeof(Kalimat));
    long muat = 1 << 24;
    d.ciri = malloc(muat * sizeof(int));
    for (int s = 0; s < d.n; s++) {
        Kalimat *k = &d.k[s];
        k->n = baca(f);
        k->label = malloc((k->n + 1) * sizeof(int));
        k->from = malloc((k->n + 1) * sizeof(int));
        for (int i = 0; i < k->n; i++) {
            k->label[i] = baca(f);
            int m = baca(f);
            k->from[i] = (int)d.total;
            while (d.total + m > muat) { muat *= 2; d.ciri = realloc(d.ciri, muat * sizeof(int)); }
            for (int j = 0; j < m; j++) d.ciri[d.total++] = baca(f);
        }
        k->from[k->n] = (int)d.total;
    }
    fclose(f);
    return d;
}

static float W[DIM][T], G2[DIM][T], TR[T][T], TR2[T][T], ST[T], ST2[T];

static float logsum(const float *x) {
    float m = x[0];
    for (int i = 1; i < T; i++) if (x[i] > m) m = x[i];
    if (m < -1e20f) return m;
    float s = 0;
    for (int i = 0; i < T; i++) s += expf(x[i] - m);
    return m + logf(s);
}

/* Maju-mundur; label >= 0 membatasi peran kata itu. Mengisi peluang kata pu dan peralihan pt. */
static float ruas(int n, float (*s)[T], const int *label, float (*pu)[T], float pt[T][T]) {
    static float fw[512][T], bw[512][T];
    float t[T];
#define SK(i, y) (label && label[i] >= 0 && label[i] != (y) ? -1e30f : s[i][y])
    for (int y = 0; y < T; y++) fw[0][y] = ST[y] + SK(0, y);
    for (int i = 1; i < n; i++) for (int y = 0; y < T; y++) {
        for (int p = 0; p < T; p++) t[p] = fw[i - 1][p] + TR[p][y];
        fw[i][y] = logsum(t) + SK(i, y);
    }
    for (int y = 0; y < T; y++) bw[n - 1][y] = 0;
    for (int i = n - 2; i >= 0; i--) for (int y = 0; y < T; y++) {
        for (int q = 0; q < T; q++) t[q] = TR[y][q] + SK(i + 1, q) + bw[i + 1][q];
        bw[i][y] = logsum(t);
    }
    float z = logsum(fw[n - 1]);
    for (int i = 0; i < n; i++) for (int y = 0; y < T; y++) pu[i][y] = expf(fw[i][y] + bw[i][y] - z);
    memset(pt, 0, sizeof(float) * T * T);
    for (int i = 1; i < n; i++) for (int p = 0; p < T; p++) for (int y = 0; y < T; y++)
        pt[p][y] += expf(fw[i - 1][p] + TR[p][y] + SK(i, y) + bw[i][y] - z);
    return z;
}

static void skor(const Data *d, const Kalimat *k, float (*s)[T]) {
    for (int i = 0; i < k->n; i++) {
        float *o = s[i];
        for (int y = 0; y < T; y++) o[y] = 0;
        for (int j = k->from[i]; j < k->from[i + 1]; j++) { const float *w = W[d->ciri[j]]; for (int y = 0; y < T; y++) o[y] += w[y]; }
    }
}

static void uji(const Data *d, const char *nama) {
    static float s[512][T], b[512][T];
    static int dari[512][T];
    long benar = 0, semua = 0, utuh = 0, kal = 0, tp[T] = {0}, ada[T] = {0}, tebak[T] = {0};
    for (int x = 0; x < d->n; x++) {
        const Kalimat *k = &d->k[x];
        if (!k->n) continue;
        skor(d, k, s);
        for (int y = 0; y < T; y++) b[0][y] = ST[y] + s[0][y];
        for (int i = 1; i < k->n; i++) for (int y = 0; y < T; y++) {
            int a = 0;
            for (int p = 1; p < T; p++) if (b[i - 1][p] + TR[p][y] > b[i - 1][a] + TR[a][y]) a = p;
            b[i][y] = b[i - 1][a] + TR[a][y] + s[i][y];
            dari[i][y] = a;
        }
        int y = 0, salah = 0;
        for (int q = 1; q < T; q++) if (b[k->n - 1][q] > b[k->n - 1][y]) y = q;
        for (int i = k->n - 1; i >= 0; i--) {
            int l = k->label[i];
            if (l >= 0) { semua++; ada[l]++; tebak[y]++; if (l == y) { benar++; tp[l]++; } else salah++; }
            if (i) y = dari[i][y];
        }
        kal++; if (!salah) utuh++;
    }
    printf("%s: kata %.2f%%  kalimat utuh %.2f%%", nama, 100.0 * benar / semua, 100.0 * utuh / kal);
    const char *n[T] = {"lain", "problem", "tindakan", "lokasi", "mekanik", "tunggu", "orang"};
    for (int l = 0; l < T; l++) printf("  %s %.1f/%.1f", n[l], 100.0 * tp[l] / (tebak[l] ? tebak[l] : 1), 100.0 * tp[l] / (ada[l] ? ada[l] : 1));
    printf("\n"); fflush(stdout);
}

int main(int c, char **v) {
    if (c < 4) return 1;
    Data latih = muat(v[1]), u = muat(v[2]);
    int epoch = c > 4 ? atoi(v[4]) : 4;
    float laju = c > 5 ? atof(v[5]) : 0.1f, l2 = c > 6 ? atof(v[6]) : 1e-6f;
    printf("%d kalimat latih, %d uji\n", latih.n, u.n);
    static float s[512][T], pu[512][T], po[512][T], tu[T][T], to[T][T];
    int *urut = malloc(latih.n * sizeof(int));
    for (int i = 0; i < latih.n; i++) urut[i] = i;
    srand(7);
    for (int e = 0; e < epoch; e++) {
        for (int i = latih.n - 1; i > 0; i--) { int j = (int)(((long)rand() * RAND_MAX + rand()) % (i + 1)); if (j < 0) j = -j; int t = urut[i]; urut[i] = urut[j]; urut[j] = t; }
        double rugi = 0;
        for (int x = 0; x < latih.n; x++) {
            Kalimat *k = &latih.k[urut[x]];
            if (k->n < 1 || k->n > 500) continue;
            skor(&latih, k, s);
            float z = ruas(k->n, s, 0, pu, tu);
            float o = ruas(k->n, s, k->label, po, to);
            rugi += z - o;
            for (int i = 0; i < k->n; i++) {
                float g[T];
                float besar = 0;
                for (int y = 0; y < T; y++) { g[y] = pu[i][y] - po[i][y]; besar += fabsf(g[y]); }
                if (besar < 1e-4f) continue;
                for (int j = k->from[i]; j < k->from[i + 1]; j++) {
                    int f = latih.ciri[j];
                    for (int y = 0; y < T; y++) {
                        float gg = g[y] + l2 * W[f][y];
                        G2[f][y] += gg * gg;
                        W[f][y] -= laju * gg / (sqrtf(G2[f][y]) + 1e-3f) ;
                    }
                }
            }
            for (int p = 0; p < T; p++) for (int y = 0; y < T; y++) { float g = tu[p][y] - to[p][y]; TR2[p][y] += g * g; TR[p][y] -= laju * g / (sqrtf(TR2[p][y]) + 1e-3f); }
            for (int y = 0; y < T; y++) { float g = pu[0][y] - po[0][y]; ST2[y] += g * g; ST[y] -= laju * g / (sqrtf(ST2[y]) + 1e-3f); }
        }
        printf("epoch %d rugi %.4f  ", e + 1, rugi / latih.n);
        uji(&u, "uji");
    }
    float maks = 0;
    for (int f = 0; f < DIM; f++) for (int y = 0; y < T; y++) if (fabsf(W[f][y]) > maks) maks = fabsf(W[f][y]);
    if (maks > 4) maks = 4;
    float skala = maks / 127;
    static int8_t q[DIM][T];
    for (int f = 0; f < DIM; f++) for (int y = 0; y < T; y++) {
        int i = (int)lroundf(W[f][y] / skala);
        q[f][y] = (int8_t)(i > 127 ? 127 : i < -127 ? -127 : i);
        W[f][y] = q[f][y] * skala;
    }
    uji(&u, "sesudah dibulatkan");
    FILE *f = fopen(v[3], "wb");
    int kepala[3] = {1, DIM, T};
    fwrite("BDIS", 1, 4, f); fwrite(kepala, 4, 3, f); fwrite(&skala, 4, 1, f); fwrite(TR, 4, T * T, f); fwrite(ST, 4, T, f); fwrite(q, 1, sizeof q, f);
    fclose(f);
    return 0;
}
