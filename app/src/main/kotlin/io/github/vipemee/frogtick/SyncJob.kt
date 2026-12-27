package io.github.vipemee.frogtick

import android.app.job.JobParameters
import android.app.job.JobService
import io.github.vipemee.pond.pond

/** The periodic background sync (platform scheduler: no push service, no Google). */
class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        pond.sync { jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}
