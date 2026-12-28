package ir.morvarid.desk

import android.content.Context
import ir.morvarid.desk.ai.AiGateway
import ir.morvarid.desk.ai.SecureKeys
import ir.morvarid.desk.ai.AiStore
import ir.morvarid.desk.analytics.PriceEngine
import ir.morvarid.desk.cloud.CloudSync
import ir.morvarid.desk.data.db.AppDatabase
import ir.morvarid.desk.data.prefs.SettingsStore
import ir.morvarid.desk.data.repo.AreaRepository
import ir.morvarid.desk.data.repo.CrmRepository
import ir.morvarid.desk.data.repo.ListingRepository
import ir.morvarid.desk.data.repo.SyncStore
import ir.morvarid.desk.notify.Notifier
import ir.morvarid.desk.scrape.ScrapeEngine

/**
 * Hand-rolled service locator: the app is a single-process personal tool, so a full
 * DI framework would be ceremony without payoff.
 */
class AppContainer(val context: Context) {

    val settings: SettingsStore by lazy { SettingsStore(context) }
    val notifier: Notifier by lazy { Notifier(context, settings) }
    val syncStore: SyncStore by lazy { SyncStore(context) }

    val db: AppDatabase by lazy { AppDatabase.build(context) }

    val areaRepository: AreaRepository by lazy {
        AreaRepository(db.areaDao(), db.listingDao(), db.pricePointDao())
    }
    val listingRepository: ListingRepository by lazy {
        ListingRepository(db.listingDao(), db.pricePointDao(), areaRepository)
    }
    val crmRepository: CrmRepository by lazy {
        CrmRepository(db.customerDao(), db.reminderDao(), db.interactionDao())
    }

    val priceEngine: PriceEngine by lazy { PriceEngine }

    val scrapeEngine: ScrapeEngine by lazy {
        ScrapeEngine(context, settings, areaRepository, listingRepository, notifier)
    }

    /** The assistant's three building blocks; the agent itself lives in the ViewModel. */
    val aiGateway: AiGateway by lazy { AiGateway() }
    val aiStore: AiStore by lazy { AiStore(context) }
    val secureKeys: SecureKeys by lazy { SecureKeys(context) }

    val cloudSync: CloudSync by lazy {
        CloudSync(context, syncStore, areaRepository, listingRepository, crmRepository)
    }
}
