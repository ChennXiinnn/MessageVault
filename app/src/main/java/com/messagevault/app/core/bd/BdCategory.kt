package com.messagevault.app.core.bd

/** Pembagian tab laporan. Pekerjaan terjadwal punya tab sendiri; sisanya dibagi menurut status unit. */
enum class BdCategory(val label: String) {
    BD("BD"), CONTINUE("Continue"), RFU("RFU"), SERVICE("Service"), GREASING("Greasing & Inspeksi"), RUNNING("Masih running");

    companion object {
        fun of(job: BdJob, status: BdStatus): BdCategory = when (job) {
            BdJob.GREASING, BdJob.INSPEKSI -> GREASING
            BdJob.SERVICE, BdJob.MIDLIFE, BdJob.ROLLING_TYRE, BdJob.SCHEDULE -> SERVICE
            BdJob.BREAKDOWN -> when (status) {
                BdStatus.CONTINUE -> CONTINUE
                BdStatus.RFU -> RFU
                BdStatus.RUNNING -> RUNNING
                BdStatus.BD, BdStatus.BELUM_TERTULIS -> BD
            }
        }

        /** Satu pesan berisi beberapa unit bisa masuk ke beberapa tab. */
        fun of(units: List<BdUnit>, job: BdJob, status: BdStatus): Set<BdCategory> =
            if (units.isEmpty()) setOf(of(job, status)) else units.map { of(it.job, it.status) }.toSet()
    }
}
