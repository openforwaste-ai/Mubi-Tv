package com.nuvio.tv.data.repository

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job as CoroutineJob
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Background runner for [CatalogHealthCrawler]: the system wakes the
 * app process on a periodic job (network connected, battery not low,
 * persisted across reboots), the crawler processes a bounded burst
 * of titles, then the process can sleep again. This keeps server
 * research progressing even when the user has swiped the app away —
 * without a permanent foreground service or notification draining
 * battery. Android controls exact timing and may defer runs while
 * the device idles or OEM battery savers intervene; the persisted
 * queue simply resumes on the next run.
 */
@AndroidEntryPoint
class CatalogCrawlerJobService : JobService() {

    @Inject
    lateinit var crawler: CatalogHealthCrawler

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: CoroutineJob? = null

    override fun onStartJob(params: JobParameters): Boolean {
        runningJob = serviceScope.launch {
            try {
                ServerHealthStore.initialize(applicationContext)
                crawler.runBurst(
                    maxTitles = MAX_TITLES_PER_RUN,
                    deadlineMs = MAX_RUN_MINUTES_MS
                )
            } finally {
                jobFinished(params, false)
                serviceScope.cancel()
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        runningJob?.cancel()
        runningJob = null
        return true
    }

    companion object {
        private const val JOB_ID = 42_001
        private const val INTERVAL_MS = 4L * 60L * 60L * 1000L
        private const val MAX_TITLES_PER_RUN = 60
        private const val MAX_RUN_MINUTES_MS = 8L * 60L * 1000L

        /** Idempotent: scheduling with the same job id replaces the old one. */
        fun schedule(context: Context) {
            val info = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, CatalogCrawlerJobService::class.java)
            )
                .setPeriodic(INTERVAL_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_CONNECTED)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .build()
            runCatching {
                context.getSystemService(JobScheduler::class.java)?.schedule(info)
            }
        }
    }
}
