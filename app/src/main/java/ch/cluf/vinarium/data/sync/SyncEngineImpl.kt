package ch.cluf.vinarium.data.sync

import ch.cluf.vinarium.core.CellarRules
import ch.cluf.vinarium.core.Currencies
import ch.cluf.vinarium.core.Dates
import ch.cluf.vinarium.core.DefaultLabels
import ch.cluf.vinarium.core.Defaults
import ch.cluf.vinarium.core.NotFoundException
import ch.cluf.vinarium.core.ValidationException
import ch.cluf.vinarium.data.db.SyncDao
import ch.cluf.vinarium.data.db.boolOrNull
import ch.cluf.vinarium.data.db.doubleOrNull
import ch.cluf.vinarium.data.db.intOrNull
import ch.cluf.vinarium.data.db.longOrNull
import ch.cluf.vinarium.data.db.queryFirst
import ch.cluf.vinarium.data.db.queryList
import ch.cluf.vinarium.data.db.stringOrNull
import ch.cluf.vinarium.data.db.toCellar
import ch.cluf.vinarium.data.model.Cellar
import ch.cluf.vinarium.data.model.LevelConfig
import ch.cluf.vinarium.data.model.PhotoSide
import ch.cluf.vinarium.data.model.ShelfKind
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.net.NextcloudClient
import ch.cluf.vinarium.data.net.NextcloudHttpException
import ch.cluf.vinarium.data.photo.PhotoStore
import ch.cluf.vinarium.data.repo.VinariumRepository
import ch.cluf.vinarium.settings.AppPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/**
 * Nextcloud sync engine: delta pull (server wins on conflict), outbox push,
 * Login Flow v2 and initial link flows (`PULL_SERVER` / `PUSH_LOCAL`).
 *
 * All public methods run on [Dispatchers.IO] internally; the sync and link
 * flows are serialized with a mutex. No secret is ever logged.
 */
class SyncEngineImpl(
    private val prefs: AppPrefs,
    private val syncDao: SyncDao,
    private val repository: VinariumRepository,
    private val photoStore: PhotoStore,
    private val defaultLabels: DefaultLabels,
) : SyncEngine {

    private val syncMutex = Mutex()

    private fun clientFromPrefs(): NextcloudClient = NextcloudClient(
        serverUrl = prefs.nextcloudUrl ?: error("Nextcloud URL missing"),
        login = prefs.login,
        appPassword = prefs.appPassword,
    )

    override suspend fun testConnection(
        url: String,
        login: String,
        appPassword: String,
    ): ConnectionTest = withContext(Dispatchers.IO) {
        try {
            val client = NextcloudClient(url, login.trim(), appPassword)
            val empty = client.probeServerEmpty()
            ConnectionTest(ok = true, emptyServer = empty, message = null)
        } catch (e: NextcloudHttpException) {
            ConnectionTest(ok = false, emptyServer = null, message = e.message ?: "HTTP ${e.statusCode}")
        } catch (e: Exception) {
            ConnectionTest(ok = false, emptyServer = null, message = e.message ?: e.javaClass.simpleName)
        }
    }

    override suspend fun startLoginFlow(url: String): LoginFlowSession = withContext(Dispatchers.IO) {
        NextcloudClient.startLoginFlow(url)
    }

    override suspend fun pollLoginFlow(session: LoginFlowSession): LoginCredentials =
        withContext(Dispatchers.IO) {
            NextcloudClient.pollLoginFlow(session)
        }

    override suspend fun probeServerEmpty(): Boolean = withContext(Dispatchers.IO) {
        if (!prefs.isConfigured) {
            throw IllegalStateException("Nextcloud is not configured")
        }
        clientFromPrefs().probeServerEmpty()
    }

    override suspend fun completeLink(mode: CompleteLinkMode): SyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            if (!prefs.isConfigured) {
                return@withLock SyncResult(false, message = "Nextcloud credentials missing")
            }
            val client = try {
                clientFromPrefs()
            } catch (e: Exception) {
                return@withLock SyncResult(false, message = e.message ?: "Invalid Nextcloud configuration")
            }
            try {
                when (mode) {
                    CompleteLinkMode.PULL_SERVER -> completePullServer(client)
                    CompleteLinkMode.PUSH_LOCAL -> completePushLocal(client)
                }
            } catch (e: Exception) {
                SyncResult(false, message = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    override suspend fun syncNow(): SyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            if (!prefs.linked) {
                return@withLock SyncResult(
                    ok = false,
                    message = "Not linked to Nextcloud",
                    failure = SyncFailureKind.NOT_LINKED,
                )
            }
            if (!prefs.isConfigured) {
                return@withLock SyncResult(
                    ok = false,
                    message = "Nextcloud credentials missing",
                    failure = SyncFailureKind.NOT_LINKED,
                )
            }
            val client = try {
                clientFromPrefs()
            } catch (e: Exception) {
                return@withLock SyncResult(
                    ok = false,
                    message = e.message ?: "Invalid Nextcloud configuration",
                    failure = SyncFailureKind.PERMANENT,
                )
            }
            try {
                runSync(client)
            } catch (e: Exception) {
                SyncResult(
                    ok = false,
                    message = e.message ?: e.javaClass.simpleName,
                    failure = SyncErrors.failureKindFor(e),
                )
            }
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            prefs.clearLink()
            syncDao.clearOutbox()
            syncDao.deleteSetting(SyncDao.KEY_CURSOR)
        }
    }

    // -----------------------------------------------------------------------
    // Linked-mode cellar management (server is the source of truth)
    // -----------------------------------------------------------------------

    override suspend fun createCellar(
        name: String,
        currency: String,
        location: String?,
    ): Cellar = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val client = linkedClient()
            val clean = CellarRules.cleanNewCellar(name, currency, location)
            val response = cellarRequest("Création de la cave impossible") {
                client.requestJson(
                    "POST",
                    CellarApi.CELLARS_PATH,
                    CellarApi.createBody(clean.name, clean.currency, location = clean.location),
                ).jsonObject()
            }
            val remote = CellarApi.parse(response)
            val uuid = remote.uuid
                ?: throw IOException("Création de la cave impossible : réponse serveur sans uuid")
            val merged = CellarApi.toServerJson(
                RemoteCellar(
                    id = remote.id,
                    uuid = uuid,
                    name = remote.name.ifBlank { clean.name },
                    currency = clean.currency,
                    location = remote.location ?: clean.location,
                    createdAt = remote.createdAt ?: Dates.formatTimestamp(),
                ),
            )
            syncDao.upsertFromServer("cellar", merged, 0L)
            pullAfterCellarChange(client)
            loadLocalCellar(uuid)
                ?: throw IOException("Cave créée sur Nextcloud mais introuvable localement")
        }
    }

    override suspend fun updateCellar(
        uuid: String,
        name: String?,
        currency: String?,
        location: String?,
        updateLocation: Boolean,
    ): Cellar = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val client = linkedClient()
            val clean = CellarRules.cleanUpdateCellar(name, currency, location, updateLocation)
            val local = loadLocalCellar(uuid) ?: throw NotFoundException("Cellar $uuid not found")
            val serverId = local.serverId
                ?: throw IOException("Modification de la cave impossible : cave non synchronisée")
            val response = cellarRequest("Modification de la cave impossible") {
                client.requestJson(
                    "PATCH",
                    CellarApi.cellarPath(serverId),
                    CellarApi.updateBody(
                        name = clean.name,
                        currency = clean.currency,
                        location = clean.location,
                        updateLocation = clean.updateLocation,
                    ),
                ).jsonObjectOrNull()
            }
            val remote = response?.let { runCatching { CellarApi.parse(it) }.getOrNull() }
            val merged = CellarApi.toServerJson(
                RemoteCellar(
                    id = remote?.id ?: serverId,
                    uuid = remote?.uuid ?: uuid,
                    name = clean.name ?: remote?.name?.takeIf { it.isNotBlank() } ?: local.name,
                    currency = clean.currency ?: local.currency,
                    location = if (clean.updateLocation) {
                        clean.location
                    } else {
                        local.location
                    },
                    createdAt = remote?.createdAt ?: local.createdAt,
                ),
            )
            syncDao.upsertFromServer("cellar", merged, local.version)
            pullAfterCellarChange(client)
            loadLocalCellar(uuid) ?: throw NotFoundException("Cellar $uuid not found")
        }
    }

    override suspend fun deleteCellar(uuid: String): Int = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val client = linkedClient()
            val local = CellarRules.requireDeletable(repository.listCellars(), uuid)
            val serverId = local.serverId
                ?: throw IOException("Suppression de la cave impossible : cave non synchronisée")
            val parked = syncDao.database.queryFirst(
                "SELECT COUNT(*) FROM bottle WHERE slot_id IN (" +
                    "SELECT s.id FROM slot s " +
                    "JOIN compartment c ON s.compartment_id = c.id " +
                    "JOIN shelf sh ON c.shelf_id = sh.id WHERE sh.cellar_id = ?)",
                arrayOf(local.id.toString()),
            ) { it.getInt(0) } ?: 0
            cellarRequest("Suppression de la cave impossible") {
                client.requestJson("DELETE", CellarApi.cellarPath(serverId), null)
            }
            syncDao.deleteFromServer("cellar", uuid)
            if (prefs.activeCellarUuid == uuid) prefs.activeCellarUuid = null
            pullAfterCellarChange(client)
            parked
        }
    }

    private fun linkedClient(): NextcloudClient {
        if (!prefs.linked) throw IllegalStateException("Not linked to Nextcloud")
        if (!prefs.isConfigured) throw IOException("Nextcloud credentials missing")
        return try {
            clientFromPrefs()
        } catch (e: Exception) {
            throw IOException(e.message ?: "Invalid Nextcloud configuration", e)
        }
    }

    private fun <T> cellarRequest(action: String, block: () -> T): T = try {
        block()
    } catch (e: ValidationException) {
        throw e
    } catch (e: NextcloudHttpException) {
        throw IOException("$action : ${e.message ?: "HTTP ${e.statusCode}"}", e)
    } catch (e: IOException) {
        throw IOException("$action : ${e.message ?: e.javaClass.simpleName}", e)
    }

    private fun loadLocalCellar(uuid: String): Cellar? = syncDao.database.queryFirst(
        "SELECT * FROM cellar WHERE uuid = ?",
        arrayOf(uuid),
    ) { it.toCellar() }

    /** Refresh the local mirror after a successful API write; the next sync is authoritative. */
    private fun pullAfterCellarChange(client: NextcloudClient) {
        val puller = SyncPuller(client, syncDao, repository, photoStore)
        try {
            puller.pullAll()
        } catch (_: Exception) {
            // The server write already succeeded; local will converge on the next sync.
        }
    }

    // -----------------------------------------------------------------------
    // Link completion
    // -----------------------------------------------------------------------

    private fun completePullServer(client: NextcloudClient): SyncResult {
        repository.resetLocalData()
        repository.setSyncCursor(0)
        val puller = SyncPuller(client, syncDao, repository, photoStore)
        val outcome = puller.pullAll()
        if (!outcome.ok) {
            return SyncResult(
                ok = false,
                pulled = outcome.pulled,
                conflicts = outcome.conflicts,
                downloadedPhotos = outcome.downloadedPhotos,
                message = outcome.message,
            )
        }
        prefs.linked = true
        prefs.lastSyncAt = Dates.formatTimestamp()
        return SyncResult(
            ok = true,
            pulled = outcome.pulled,
            conflicts = outcome.conflicts,
            downloadedPhotos = outcome.downloadedPhotos,
            message = outcome.message,
        )
    }

    private fun completePushLocal(client: NextcloudClient): SyncResult {
        if (!client.probeServerEmpty()) {
            return SyncResult(false, message = "Server already has data: use PULL_SERVER instead")
        }
        val snapshot = snapshotLocalStructure()
        syncDao.clearOutbox()
        clearLocalStructure()
        createServerStructure(client, snapshot.cellars)

        val puller = SyncPuller(client, syncDao, repository, photoStore)
        repository.setSyncCursor(0)
        val pull0 = puller.pullAll()
        if (!pull0.ok) {
            return SyncResult(
                ok = false,
                pulled = pull0.pulled,
                downloadedPhotos = pull0.downloadedPhotos,
                message = "Server structure import failed: ${pull0.message}",
            )
        }

        val slotMap = buildServerSlotMap()
        val warnings = mutableListOf<String>()
        val failedVintagePhotos = mutableMapOf<String, ByteArray>()
        var pushed = 0
        pushed += pushLocalProducers(client)
        pushed += pushLocalWines(client)
        pushed += pushLocalVintages(client)
        pushed += pushLocalPurchases(client)
        pushed += pushLocalBottles(client, snapshot.placements, slotMap, warnings)
        pushed += pushLocalPhotos(client, warnings, failedVintagePhotos)

        val pull2 = puller.pullAll()
        // A label photo that failed to upload is absent server-side; the final pull
        // would delete the local file, so restore it from the bytes we still hold.
        for ((path, bytes) in failedVintagePhotos) {
            if (!photoStore.exists(path)) {
                try {
                    photoStore.importFromBytes(bytes, path)
                } catch (_: Exception) {
                    // best effort: the warning already reports the failed upload
                }
            }
        }
        val basePhotos = pull0.downloadedPhotos + pull2.downloadedPhotos
        val basePulled = pull0.pulled + pull2.pulled
        val baseConflicts = pull0.conflicts + pull2.conflicts
        if (!pull2.ok) {
            return SyncResult(
                ok = false,
                pulled = basePulled,
                pushed = pushed,
                conflicts = baseConflicts,
                downloadedPhotos = basePhotos,
                message = "Push finished but reconciliation failed: ${pull2.message}",
            )
        }

        prefs.linked = true
        prefs.lastSyncAt = Dates.formatTimestamp()
        val warningsMessage = if (warnings.isEmpty()) {
            null
        } else {
            "${warnings.size} warning(s): ${warnings.take(5).joinToString("; ")}"
        }
        return SyncResult(
            ok = true,
            pulled = basePulled,
            pushed = pushed,
            conflicts = baseConflicts,
            downloadedPhotos = basePhotos,
            message = warningsMessage,
        )
    }

    // -----------------------------------------------------------------------
    // Sync run: pull -> push outbox -> pull
    // -----------------------------------------------------------------------

    private fun runSync(client: NextcloudClient): SyncResult {
        val puller = SyncPuller(client, syncDao, repository, photoStore)
        val pusher = SyncPusher(client, syncDao, photoStore)
        val messages = mutableListOf<String>()

        val pull1 = puller.pullAll()
        if (!pull1.ok) {
            return SyncResult(
                ok = false,
                pulled = pull1.pulled,
                conflicts = pull1.conflicts,
                downloadedPhotos = pull1.downloadedPhotos,
                message = pull1.message,
                failure = pull1.failure,
            )
        }
        pull1.message?.let(messages::add)

        val push = pusher.pushAll()
        push.message?.let(messages::add)

        var pull2: PullOutcome? = null
        if (!push.aborted) {
            pull2 = puller.pullAll()
            pull2.message?.let(messages::add)
        }

        val ok = push.ok && pull2?.ok == true
        if (ok) {
            prefs.lastSyncAt = Dates.formatTimestamp()
        }
        val pull2Failure = pull2?.takeIf { !it.ok }?.failure
        val failure = when {
            ok -> SyncFailureKind.NONE
            push.aborted -> push.failure
            pull2Failure != null -> pull2Failure
            push.failure != SyncFailureKind.NONE -> push.failure
            else -> SyncFailureKind.PERMANENT
        }
        return SyncResult(
            ok = ok,
            pulled = pull1.pulled + (pull2?.pulled ?: 0),
            pushed = push.pushed,
            conflicts = pull1.conflicts + (pull2?.conflicts ?: 0),
            downloadedPhotos = pull1.downloadedPhotos + (pull2?.downloadedPhotos ?: 0),
            message = if (messages.isEmpty()) null else messages.joinToString("; "),
            failure = failure,
        )
    }

    // -----------------------------------------------------------------------
    // PUSH_LOCAL: local structure snapshot, server structure rebuild
    // -----------------------------------------------------------------------

    private fun snapshotLocalStructure(): LocalStructureSnapshot {
        val db = syncDao.database
        val cellarIndexById = HashMap<Long, Int>()
        val shelfIndexById = HashMap<Long, Int>()
        val compartmentIndexById = HashMap<Long, Int>()

        val cellarRows = db.queryList(
            "SELECT id, uuid, name, currency, location FROM cellar ORDER BY id ASC",
        ) { c ->
            LocalCellarRow(
                id = c.getLong(0),
                uuid = c.getString(1),
                name = c.getString(2),
                currency = Currencies.sanitize(c.stringOrNull("currency")),
                location = c.stringOrNull("location"),
            )
        }
        val cellars = cellarRows.mapIndexed { cellarIndex, cellarRow ->
            val cellarId = cellarRow.id
            cellarIndexById[cellarId] = cellarIndex
            val shelfRows = db.queryList(
                "SELECT id, name, sort_order, kind FROM shelf WHERE cellar_id = ? ORDER BY sort_order ASC, id ASC",
                arrayOf(cellarId.toString()),
            ) { c ->
                LocalShelfRow(
                    id = c.getLong(0),
                    name = c.getString(1),
                    sortOrder = c.getInt(2),
                    kind = ShelfKind.fromWireOrShelf(c.stringOrNull("kind")),
                )
            }
            val shelves = shelfRows.mapIndexed { shelfIndex, row ->
                val shelfId = row.id
                shelfIndexById[shelfId] = shelfIndex
                val compRows = db.queryList(
                    "SELECT id, label, sort_order FROM compartment WHERE shelf_id = ? ORDER BY sort_order ASC, id ASC",
                    arrayOf(shelfId.toString()),
                ) { c -> Triple(c.getLong(0), c.getString(1), c.getInt(2)) }
                val compartments = compRows.mapIndexed { compIndex, compRow ->
                    val compId = compRow.first
                    val label = compRow.second
                    val compSort = compRow.third
                    compartmentIndexById[compId] = compIndex
                    val levels = db.queryList(
                        """
                        SELECT columns_front, columns_back FROM level
                        WHERE compartment_id = ?
                        ORDER BY level_number ASC, sort_order ASC, id ASC
                        """.trimIndent(),
                        arrayOf(compId.toString()),
                    ) { c ->
                        LevelConfig(
                            columnsFront = c.getInt(0),
                            columnsBack = if (c.isNull(1)) null else c.getInt(1),
                        )
                    }
                    LocalCompartmentSnapshot(label = label, sortOrder = compSort, levels = levels)
                }
                LocalShelfSnapshot(
                    name = row.name,
                    sortOrder = row.sortOrder,
                    kind = row.kind,
                    compartments = compartments,
                )
            }
            LocalCellarSnapshot(
                uuid = cellarRow.uuid,
                name = cellarRow.name,
                currency = cellarRow.currency,
                location = cellarRow.location,
                shelves = shelves,
            )
        }

        val placements = HashMap<String, SlotKey>()
        db.queryList(
            """
            SELECT b.uuid, s.level, s.row, s.column, s.compartment_id, c.shelf_id, sh.cellar_id
            FROM bottle b
            JOIN slot s ON s.id = b.slot_id
            JOIN compartment c ON c.id = s.compartment_id
            JOIN shelf sh ON sh.id = c.shelf_id
            WHERE b.status = 'in_storage'
            ORDER BY b.id ASC
            """.trimIndent(),
        ) { c ->
            val cellarIndex = cellarIndexById[c.getLong(6)]
            val shelfIndex = shelfIndexById[c.getLong(5)]
            val compartmentIndex = compartmentIndexById[c.getLong(4)]
            val row = SlotRow.fromWire(c.getString(2))
            if (cellarIndex != null && shelfIndex != null && compartmentIndex != null && row != null) {
                placements[c.getString(0)] = SlotKey(
                    cellarIndex = cellarIndex,
                    shelfIndex = shelfIndex,
                    compartmentIndex = compartmentIndex,
                    level = c.getInt(1),
                    row = row,
                    column = c.getInt(3),
                )
            }
        }
        return LocalStructureSnapshot(cellars = cellars, placements = placements)
    }

    private fun clearLocalStructure() {
        syncDao.transaction { db ->
            db.execSQL("UPDATE bottle SET slot_id = NULL")
            for (table in listOf("slot", "level", "compartment", "shelf", "cellar")) {
                db.delete(table, null, null)
            }
            // PUSH_LOCAL recreates every entity with the local UUIDs: drop stale
            // server ids/versions from a previous link so old server deletes in
            // the journal cannot match and remove local catalog rows.
            for (table in listOf("producer", "wine", "vintage", "purchase", "bottle", "tasting")) {
                db.execSQL("UPDATE $table SET server_id = NULL, version = 0")
            }
        }
    }

    /**
     * Empties the server structure for PUSH_LOCAL: deletes every cellar except
     * one reused target cellar (the server refuses deleting the last cellar)
     * and removes that cellar's shelves. Returns the reused server cellar id,
     * or null when the server has no cellar yet.
     */
    private fun clearServerStructure(
        client: NextcloudClient,
        localCellars: List<LocalCellarSnapshot>,
    ): Long? {
        val remoteCellars = try {
            CellarApi.parseList(client.getJsonObject(CellarApi.CELLARS_PATH))
        } catch (e: NextcloudHttpException) {
            if (e.statusCode == 404) {
                throw IOException("Ce serveur Nextcloud ne gère pas plusieurs caves (Vinarium 0.10.0+ requis)")
            }
            throw e
        }
        if (localCellars.isEmpty()) return null
        val kept = remoteCellars.firstOrNull { it.id != null }
        kept?.id?.let { clearServerCellarShelves(client, it) }
        for (cellar in remoteCellars) {
            val id = cellar.id ?: continue
            if (id != kept?.id) {
                client.requestJson("DELETE", CellarApi.cellarPath(id), null)
            }
        }
        return kept?.id
    }

    private fun clearServerCellarShelves(client: NextcloudClient, cellarId: Long) {
        val detail = try {
            client.getJsonObject(CellarApi.cellarPath(cellarId))
        } catch (e: NextcloudHttpException) {
            if (e.statusCode == 404) return
            throw e
        }
        val shelves = detail.optJSONArray("shelves") ?: return
        for (i in 0 until shelves.length()) {
            val shelfId = shelves.optJSONObject(i)?.optJSONObject("shelf")?.optLong("id", -1L) ?: -1L
            if (shelfId > 0L) {
                client.requestJson("DELETE", "/cellar/shelves/$shelfId", null)
            }
        }
    }

    private fun createServerStructure(client: NextcloudClient, cellars: List<LocalCellarSnapshot>) {
        if (cellars.isEmpty()) return
        val reusedCellarId = clearServerStructure(client, cellars)
        for ((index, local) in cellars.withIndex()) {
            val cellarId: Long = if (index == 0 && reusedCellarId != null) {
                client.requestJson(
                    "PATCH",
                    CellarApi.cellarPath(reusedCellarId),
                    CellarApi.updateBody(
                        name = local.name,
                        currency = local.currency,
                        location = local.location,
                        updateLocation = true,
                    ),
                )
                reusedCellarId
            } else {
                val response = client.requestJson(
                    "POST",
                    CellarApi.CELLARS_PATH,
                    CellarApi.createBody(local.name, local.currency, local.uuid, local.location),
                ).jsonObject()
                val id = response.optLong("id", -1L)
                if (id <= 0L) throw IOException("Le serveur n'a pas renvoyé l'identifiant de la cave créée")
                id
            }
            createServerShelves(client, cellarId, local.shelves)
        }
    }

    private fun createServerShelves(
        client: NextcloudClient,
        cellarId: Long,
        shelves: List<LocalShelfSnapshot>,
    ) {
        if (shelves.isEmpty()) return
        val createdShelfIds = mutableListOf<Long>()
        for (shelf in shelves) {
            val desired = if (shelf.compartments.isEmpty()) {
                listOf(LocalCompartmentSnapshot(defaultLabels.compartmentLabel(1), 0, Defaults.DEFAULT_LEVELS_CONFIG))
            } else {
                shelf.compartments
            }
            val initialCount = minOf(desired.size, Defaults.MAX_COMPARTMENTS).coerceAtLeast(1)
            val baseLevels = desired.first().levels.ifEmpty { Defaults.DEFAULT_LEVELS_CONFIG }
            val body = CellarApi.shelfCreateBody(
                name = shelf.name,
                compartmentCount = initialCount,
                levelsConfig = baseLevels,
                kind = shelf.kind,
            )
            val shelfJson = client.requestJson("POST", CellarApi.shelvesPath(cellarId), body).jsonObject()
            val shelfId = shelfJson.optLong("id", -1L)
            if (shelfId <= 0L) throw IOException("Le serveur n'a pas renvoyé l'identifiant de l'étagère créée")
            createdShelfIds.add(shelfId)
            for (i in initialCount until desired.size) {
                val comp = desired[i]
                val compBody = JSONObject().apply {
                    put("levelsConfig", levelsConfigJson(comp.levels.ifEmpty { Defaults.DEFAULT_LEVELS_CONFIG }))
                    put("label", comp.label)
                }
                client.requestJson("POST", "/cellar/shelves/$shelfId/compartments", compBody)
            }
        }
        reconcileServerShelves(client, cellarId, shelves, createdShelfIds)
    }

    private fun reconcileServerShelves(
        client: NextcloudClient,
        cellarId: Long,
        shelves: List<LocalShelfSnapshot>,
        createdShelfIds: List<Long>,
    ) {
        val cellar = client.getJsonObject(CellarApi.cellarPath(cellarId))
        val serverShelves = cellar.optJSONArray("shelves") ?: return
        val shelfEntryById = HashMap<Long, JSONObject>()
        for (i in 0 until serverShelves.length()) {
            val entry = serverShelves.optJSONObject(i) ?: continue
            val id = entry.optJSONObject("shelf")?.optLong("id", -1L) ?: continue
            shelfEntryById[id] = entry
        }
        for ((shelfIndex, shelf) in shelves.withIndex()) {
            val shelfId = createdShelfIds.getOrNull(shelfIndex) ?: continue
            val entry = shelfEntryById[shelfId] ?: continue
            val rawComps = entry.optJSONArray("compartments") ?: JSONArray()
            val serverComps = buildList {
                for (i in 0 until rawComps.length()) {
                    val obj = rawComps.optJSONObject(i) ?: continue
                    val sortOrder = obj.optJSONObject("compartment")?.optInt("sortOrder", i) ?: i
                    add(sortOrder to obj)
                }
            }.sortedBy { it.first }.map { it.second }

            if (shelf.compartments.isEmpty()) {
                for (entryObj in serverComps) {
                    val compId = entryObj.optJSONObject("compartment")?.optLong("id", -1L) ?: -1L
                    if (compId > 0L) client.requestJson("DELETE", "/compartments/$compId", null)
                }
                continue
            }
            for ((compIndex, comp) in shelf.compartments.withIndex()) {
                val compEntry = serverComps.getOrNull(compIndex) ?: continue
                val compJson = compEntry.optJSONObject("compartment") ?: continue
                val compId = compJson.optLong("id", -1L)
                if (compId <= 0L) continue
                if (compJson.optString("label", "") != comp.label) {
                    client.requestJson(
                        "PATCH",
                        "/compartments/$compId",
                        JSONObject().put("label", comp.label),
                    )
                }
                val serverLevels = parseServerLevels(compEntry.optJSONArray("levels"))
                val desiredLevels = comp.levels.ifEmpty { Defaults.DEFAULT_LEVELS_CONFIG }
                if (serverLevels != desiredLevels) {
                    client.requestJson(
                        "PATCH",
                        "/compartments/$compId/reconfigure",
                        JSONObject().put("levelsConfig", levelsConfigJson(desiredLevels)),
                    )
                }
            }
        }
    }

    private fun levelsConfigJson(levels: List<LevelConfig>): JSONArray {
        val array = JSONArray()
        for (level in levels) {
            array.put(JSONObject().apply {
                put("columnsFront", level.columnsFront)
                put("columnsBack", level.columnsBack ?: JSONObject.NULL)
            })
        }
        return array
    }

    private fun parseServerLevels(levels: JSONArray?): List<LevelConfig> {
        if (levels == null) return emptyList()
        val items = mutableListOf<Pair<Int, LevelConfig>>()
        for (i in 0 until levels.length()) {
            val obj = levels.optJSONObject(i) ?: continue
            val number = obj.optInt("levelNumber", i)
            val front = obj.optInt("columnsFront", 0)
            val back = if (!obj.has("columnsBack") || obj.isNull("columnsBack")) null else obj.optInt("columnsBack")
            items.add(number to LevelConfig(front, back))
        }
        return items.sortedBy { it.first }.map { it.second }
    }

    /** Maps local structure coordinates after the structure pull to server slot ids. */
    private fun buildServerSlotMap(): Map<SlotKey, Long> {
        val db = syncDao.database
        val map = HashMap<SlotKey, Long>()
        val cellarIds = db.queryList("SELECT id FROM cellar ORDER BY id ASC") { it.getLong(0) }
        for ((cellarIndex, cellarId) in cellarIds.withIndex()) {
            val shelfIds = db.queryList(
                "SELECT id FROM shelf WHERE cellar_id = ? ORDER BY sort_order ASC, id ASC",
                arrayOf(cellarId.toString()),
            ) { it.getLong(0) }
            for ((shelfIndex, shelfId) in shelfIds.withIndex()) {
                val compartmentIds = db.queryList(
                    "SELECT id FROM compartment WHERE shelf_id = ? ORDER BY sort_order ASC, id ASC",
                    arrayOf(shelfId.toString()),
                ) { it.getLong(0) }
                for ((compIndex, compartmentId) in compartmentIds.withIndex()) {
                    db.queryList(
                        "SELECT level, row, column, server_id FROM slot WHERE compartment_id = ? " +
                            "ORDER BY level ASC, row ASC, column ASC",
                        arrayOf(compartmentId.toString()),
                    ) { c ->
                        val row = SlotRow.fromWire(c.getString(1))
                        val serverId = c.longOrNull("server_id")
                        if (row != null && serverId != null) {
                            map[SlotKey(cellarIndex, shelfIndex, compIndex, c.getInt(0), row, c.getInt(2))] = serverId
                        }
                    }
                }
            }
        }
        return map
    }

    // -----------------------------------------------------------------------
    // PUSH_LOCAL: direct API push of local catalog, bottles, tastings, photos
    // -----------------------------------------------------------------------

    private fun pushLocalProducers(client: NextcloudClient): Int {
        val rows = syncDao.database.queryList(
            "SELECT id, uuid, name, country, region, website, notes FROM producer ORDER BY id ASC",
        ) { c ->
            LocalProducerRow(
                id = c.getLong(0),
                uuid = c.getString(1),
                name = c.getString(2),
                country = c.stringOrNull("country"),
                region = c.stringOrNull("region"),
                website = c.stringOrNull("website"),
                notes = c.stringOrNull("notes"),
            )
        }
        var pushed = 0
        for (row in rows) {
            val body = JSONObject().apply {
                put("uuid", row.uuid)
                put("name", row.name)
                putNullableValue("country", row.country)
                putNullableValue("region", row.region)
                putNullableValue("website", row.website)
                putNullableValue("notes", row.notes)
            }
            val response = client.requestJson("POST", "/producers", body).jsonObject()
            val id = response.optLong("id", -1L)
            if (id > 0L) syncDao.updateServerId("producer", row.uuid, id)
            pushed++
        }
        return pushed
    }

    private fun pushLocalWines(client: NextcloudClient): Int {
        val rows = syncDao.database.queryList(
            """
            SELECT w.id, w.uuid, p.uuid AS producer_uuid, w.name, w.color,
                   w.appellation, w.notes, w.barcode
            FROM wine w
            JOIN producer p ON p.id = w.producer_id
            ORDER BY w.id ASC
            """.trimIndent(),
        ) { c ->
            LocalWineRow(
                id = c.getLong(0),
                uuid = c.getString(1),
                producerUuid = c.getString(2),
                name = c.getString(3),
                color = c.getString(4),
                appellation = c.stringOrNull("appellation"),
                notes = c.stringOrNull("notes"),
                barcode = c.stringOrNull("barcode"),
            )
        }
        var pushed = 0
        for (row in rows) {
            val producerId = syncDao.serverIdForUuid("producer", row.producerUuid)
                ?: throw IllegalStateException("Producer ${row.producerUuid} has no server id")
            val body = JSONObject().apply {
                put("uuid", row.uuid)
                put("producerId", producerId)
                put("name", row.name)
                put("color", row.color)
                put("data", JSONObject().apply {
                    putNullableValue("appellation", row.appellation)
                    putNullableValue("notes", row.notes)
                    putNullableValue("barcode", row.barcode)
                })
            }
            val response = client.requestJson("POST", "/wines", body).jsonObject()
            val id = response.optLong("id", -1L)
            if (id > 0L) syncDao.updateServerId("wine", row.uuid, id)
            pushed++
        }
        return pushed
    }

    private fun pushLocalVintages(client: NextcloudClient): Int {
        val rows = syncDao.database.queryList(
            """
            SELECT v.id, v.uuid, w.uuid AS wine_uuid, v.year, v.sweetness,
                   v.alcohol_percent, v.grape_varieties, v.drink_from_year,
                   v.drink_until_year, v.external_rating, v.external_rating_source,
                   v.description, v.reference_url
            FROM vintage v
            JOIN wine w ON w.id = v.wine_id
            ORDER BY v.id ASC
            """.trimIndent(),
        ) { c ->
            LocalVintageRow(
                id = c.getLong(0),
                uuid = c.getString(1),
                wineUuid = c.getString(2),
                year = c.getInt(3),
                sweetness = c.stringOrNull("sweetness"),
                alcoholPercent = c.doubleOrNull("alcohol_percent"),
                grapeVarieties = c.stringOrNull("grape_varieties"),
                drinkFromYear = c.intOrNull("drink_from_year"),
                drinkUntilYear = c.intOrNull("drink_until_year"),
                externalRating = c.doubleOrNull("external_rating"),
                externalRatingSource = c.stringOrNull("external_rating_source"),
                description = c.stringOrNull("description"),
                referenceUrl = c.stringOrNull("reference_url"),
            )
        }
        var pushed = 0
        for (row in rows) {
            val wineId = syncDao.serverIdForUuid("wine", row.wineUuid)
                ?: throw IllegalStateException("Wine ${row.wineUuid} has no server id")
            val body = JSONObject().apply {
                put("uuid", row.uuid)
                put("wineId", wineId)
                put("year", row.year)
                put("data", JSONObject().apply {
                    putNullableValue("alcoholPercent", row.alcoholPercent)
                    putNullableValue("grapeVarieties", row.grapeVarieties)
                    putNullableValue("drinkFromYear", row.drinkFromYear)
                    putNullableValue("drinkUntilYear", row.drinkUntilYear)
                    putNullableValue("externalRating", row.externalRating)
                    putNullableValue("externalRatingSource", row.externalRatingSource)
                    putNullableValue("description", row.description)
                    putNullableValue("referenceUrl", row.referenceUrl)
                    putNullableValue("sweetness", row.sweetness)
                })
            }
            val response = client.requestJson("POST", "/vintages", body).jsonObject()
            val id = response.optLong("id", -1L)
            if (id > 0L) syncDao.updateServerId("vintage", row.uuid, id)
            pushed++
        }
        return pushed
    }

    private fun pushLocalPurchases(client: NextcloudClient): Int {
        val bottleRows = listLocalBottles()
        val bottlesByPurchase = bottleRows.groupBy { it.purchaseId }
        val rows = syncDao.database.queryList(
            """
            SELECT p.id, p.uuid, v.uuid AS vintage_uuid, p.purchased_at, p.vendor,
                   p.unit_price, p.currency, p.quantity, p.bottle_size_ml, p.notes
            FROM purchase p
            JOIN vintage v ON v.id = p.vintage_id
            ORDER BY p.id ASC
            """.trimIndent(),
        ) { c ->
            LocalPurchaseRow(
                id = c.getLong(0),
                uuid = c.getString(1),
                vintageUuid = c.getString(2),
                purchasedAt = c.getString(3),
                vendor = c.stringOrNull("vendor"),
                unitPrice = c.doubleOrNull("unit_price"),
                currency = c.stringOrNull("currency"),
                quantity = c.getInt(7),
                bottleSizeMl = c.getInt(8),
                notes = c.stringOrNull("notes"),
            )
        }
        var pushed = 0
        for (row in rows) {
            val vintageId = syncDao.serverIdForUuid("vintage", row.vintageUuid)
                ?: throw IllegalStateException("Vintage ${row.vintageUuid} has no server id")
            val localBottles = bottlesByPurchase[row.id].orEmpty()
            val quantity = if (localBottles.isNotEmpty()) localBottles.size else 1
            val bottleUuids = if (localBottles.isNotEmpty()) {
                localBottles.map { it.uuid }
            } else {
                listOf(UUID.randomUUID().toString())
            }
            val body = JSONObject().apply {
                put("uuid", row.uuid)
                put("vintageId", vintageId)
                put("bottleUuids", JSONArray(bottleUuids))
                put("data", JSONObject().apply {
                    put("purchasedAt", row.purchasedAt)
                    putNullableValue("vendor", row.vendor)
                    putNullableValue("unitPrice", row.unitPrice)
                    putNullableValue("currency", row.currency)
                    put("quantity", quantity)
                    put("bottleSizeMl", row.bottleSizeMl)
                    putNullableValue("notes", row.notes)
                })
            }
            val response = client.requestJson("POST", "/purchases", body).jsonObject()
            val purchaseId = response.optJSONObject("purchase")?.optLong("id", -1L) ?: -1L
            if (purchaseId > 0L) syncDao.updateServerId("purchase", row.uuid, purchaseId)
            pushed++
            val responseBottles = response.optJSONArray("bottles") ?: JSONArray()
            if (localBottles.isEmpty()) {
                // Synthetic bottle created to satisfy the purchase API: remove it again.
                for (i in 0 until responseBottles.length()) {
                    val bottleId = responseBottles.optJSONObject(i)?.optLong("id", -1L) ?: -1L
                    if (bottleId > 0L) client.requestJson("DELETE", "/bottles/$bottleId", null)
                }
            } else {
                for (i in 0 until responseBottles.length()) {
                    val bottleObj = responseBottles.optJSONObject(i) ?: continue
                    val bottleId = bottleObj.optLong("id", -1L)
                    if (bottleId <= 0L) continue
                    val uuid = bottleObj.optString("uuid", "").trim().takeIf { it.isNotEmpty() }
                        ?: localBottles.getOrNull(i)?.uuid
                        ?: continue
                    syncDao.updateServerId("bottle", uuid, bottleId)
                }
            }
        }
        return pushed
    }

    private fun pushLocalBottles(
        client: NextcloudClient,
        placements: Map<String, SlotKey>,
        slotMap: Map<SlotKey, Long>,
        warnings: MutableList<String>,
    ): Int {
        val bottles = listLocalBottles()
        val tastingsByBottle = listLocalTastings().groupBy { it.bottleId }
        var pushed = 0
        for (bottle in bottles) {
            val bottleId = syncDao.serverIdForUuid("bottle", bottle.uuid)
            if (bottleId == null) {
                warnings.add("bottle ${bottle.uuid} has no server id")
                continue
            }
            val tastings = tastingsByBottle[bottle.id].orEmpty()
            if (bottle.status == "consumed") {
                if (tastings.isNotEmpty()) {
                    val first = tastings.first()
                    val body = JSONObject().apply {
                        put("uuid", first.uuid)
                        put("bottleId", bottleId)
                        put("data", tastingDataJson(first))
                    }
                    val response = client.requestJson("POST", "/bottles/$bottleId/consume", body).jsonObject()
                    val tastingId = response.optJSONObject("tasting")?.optLong("id", -1L) ?: -1L
                    if (tastingId > 0L) syncDao.updateServerId("tasting", first.uuid, tastingId)
                    pushed++
                    for (tasting in tastings.drop(1)) {
                        pushLocalTastingCreate(client, bottleId, tasting)
                        pushed++
                    }
                } else {
                    val synthetic = LocalTastingRow(
                        id = 0L,
                        uuid = UUID.randomUUID().toString(),
                        bottleId = bottle.id,
                        tastedAt = Dates.formatTimestamp(),
                        rating = null,
                        notes = null,
                        occasion = null,
                        companions = null,
                        wouldRebuy = null,
                    )
                    val body = JSONObject().apply {
                        put("uuid", synthetic.uuid)
                        put("bottleId", bottleId)
                        put("data", tastingDataJson(synthetic))
                    }
                    client.requestJson("POST", "/bottles/$bottleId/consume", body)
                    pushed++
                }
                continue
            }

            for (tasting in tastings) {
                pushLocalTastingCreate(client, bottleId, tasting)
                pushed++
            }
            when (bottle.status) {
                "in_storage" -> {
                    val key = placements[bottle.uuid] ?: continue
                    val slotId = slotMap[key]
                    if (slotId == null) {
                        warnings.add("slot not found on server for bottle ${bottle.uuid}")
                        continue
                    }
                    try {
                        client.requestJson("PATCH", "/bottles/$bottleId/move", JSONObject().put("slotId", slotId))
                        pushed++
                    } catch (e: NextcloudHttpException) {
                        if (e.statusCode == 409) {
                            warnings.add("slot already occupied for bottle ${bottle.uuid}")
                        } else {
                            throw e
                        }
                    }
                }

                "gifted" -> {
                    val recipient = bottle.eventRecipient?.takeIf { it.isNotBlank() } ?: "Unknown"
                    val date = bottle.eventDate?.takeIf { it.isNotBlank() } ?: Dates.today()
                    val body = JSONObject().apply {
                        put("recipient", recipient)
                        put("date", date)
                        putNullableValue("occasion", bottle.eventNote)
                    }
                    client.requestJson("PATCH", "/bottles/$bottleId/gift", body)
                    pushed++
                }

                "lost" -> {
                    val date = bottle.eventDate?.takeIf { it.isNotBlank() } ?: Dates.today()
                    val body = JSONObject().apply {
                        put("date", date)
                        putNullableValue("reason", bottle.eventNote)
                    }
                    client.requestJson("PATCH", "/bottles/$bottleId/lose", body)
                    pushed++
                }
            }
        }
        return pushed
    }

    private fun pushLocalTastingCreate(client: NextcloudClient, bottleId: Long, tasting: LocalTastingRow) {
        val body = JSONObject().apply {
            put("uuid", tasting.uuid)
            put("bottleId", bottleId)
            put("data", tastingDataJson(tasting))
        }
        val response = client.requestJson("POST", "/bottles/$bottleId/tastings", body).jsonObject()
        val id = response.optLong("id", -1L)
        if (id > 0L) syncDao.updateServerId("tasting", tasting.uuid, id)
    }

    private fun pushLocalPhotos(
        client: NextcloudClient,
        warnings: MutableList<String>,
        failedVintagePhotos: MutableMap<String, ByteArray>,
    ): Int {
        var pushed = 0
        val vintageUuids = syncDao.database.queryList(
            "SELECT uuid FROM vintage ORDER BY id ASC",
        ) { it.getString(0) }
        for (uuid in vintageUuids) {
            val sid = syncDao.serverIdForUuid("vintage", uuid) ?: continue
            for (side in PhotoSide.values()) {
                val path = photoStore.vintagePhotoPath(uuid, side)
                if (!photoStore.exists(path)) continue
                val bytes = photoStore.readBytes(path)
                if (bytes == null) {
                    warnings.add("label photo ${side.wire} for $uuid unreadable")
                    continue
                }
                try {
                    val response = client.uploadPhoto(
                        "/vintages/$sid/photo/${side.wire}",
                        bytes,
                        "${uuid}_${side.wire}.jpg",
                    ).jsonObjectOrNull()
                    val fileId = response?.optLong("fileId", -1L) ?: -1L
                    if (fileId > 0L) syncDao.updateVintagePhotoFileId(uuid, side, fileId)
                    pushed++
                } catch (e: Exception) {
                    failedVintagePhotos[path] = bytes
                    warnings.add("label photo ${side.wire} for $uuid not uploaded (${e.message ?: e.javaClass.simpleName})")
                }
            }
        }

        val tastingUuids = syncDao.database.queryList(
            "SELECT uuid FROM tasting ORDER BY id ASC",
        ) { it.getString(0) }
        for (uuid in tastingUuids) {
            val sid = syncDao.serverIdForUuid("tasting", uuid) ?: continue
            val dir = SyncPhotoPlanner.tastingPhotoDir(uuid)
            val localFiles = photoStore.list(dir)
                .filter { !it.substringAfterLast('/').startsWith("server_") }
            for (path in localFiles) {
                val bytes = photoStore.readBytes(path)
                if (bytes == null) {
                    warnings.add("tasting photo $path unreadable")
                    continue
                }
                try {
                    val response = client.uploadPhoto(
                        "/tastings/$sid/photo",
                        bytes,
                        path.substringAfterLast('/'),
                    ).jsonObjectOrNull()
                    val ids = parsePhotoIdsResponse(response)
                    if (ids != null) {
                        val previous = syncDao.tastingPhotoFileIds(uuid)
                        syncDao.updateTastingPhotoFileIds(uuid, ids)
                        val newId = SyncPhotoPlanner.singleNewFileId(previous, ids)
                        if (newId != null) renameLocalTastingPhoto(path, uuid, newId)
                    }
                    pushed++
                } catch (e: Exception) {
                    warnings.add("tasting photo $path not uploaded (${e.message ?: e.javaClass.simpleName})")
                }
            }
        }
        return pushed
    }

    private fun renameLocalTastingPhoto(localPath: String, tastingUuid: String, fileId: Long) {
        try {
            val source = photoStore.resolve(localPath)
            if (!source.isFile) return
            val target = photoStore.resolve(SyncPhotoPlanner.serverTastingPhotoPath(tastingUuid, fileId))
            if (source.canonicalPath == target.canonicalPath) return
            target.parentFile?.mkdirs()
            if (target.exists()) target.delete()
            if (!source.renameTo(target)) {
                target.writeBytes(source.readBytes())
                source.delete()
            }
        } catch (_: Exception) {
            // best effort only
        }
    }

    private fun parsePhotoIdsResponse(response: JSONObject?): List<Long>? {
        if (response == null) return null
        val array = response.optJSONArray("photo_file_ids")
            ?: response.optJSONArray("photoFileIds")
            ?: return null
        val ids = mutableListOf<Long>()
        for (i in 0 until array.length()) {
            val id = array.optLong(i, -1L)
            if (id > 0L) ids.add(id)
        }
        return ids
    }

    private fun listLocalBottles(): List<LocalBottleRow> =
        syncDao.database.queryList(
            "SELECT id, uuid, purchase_id, status, event_date, event_recipient, event_note " +
                "FROM bottle ORDER BY id ASC",
        ) { c ->
            LocalBottleRow(
                id = c.getLong(0),
                uuid = c.getString(1),
                purchaseId = c.getLong(2),
                status = c.getString(3),
                eventDate = c.stringOrNull("event_date"),
                eventRecipient = c.stringOrNull("event_recipient"),
                eventNote = c.stringOrNull("event_note"),
            )
        }

    private fun listLocalTastings(): List<LocalTastingRow> =
        syncDao.database.queryList(
            "SELECT id, uuid, bottle_id, tasted_at, rating, notes, occasion, companions, would_rebuy " +
                "FROM tasting ORDER BY id ASC",
        ) { c ->
            LocalTastingRow(
                id = c.getLong(0),
                uuid = c.getString(1),
                bottleId = c.getLong(2),
                tastedAt = c.getString(3),
                rating = c.doubleOrNull("rating"),
                notes = c.stringOrNull("notes"),
                occasion = c.stringOrNull("occasion"),
                companions = c.stringOrNull("companions"),
                wouldRebuy = c.boolOrNull("would_rebuy"),
            )
        }

    private fun tastingDataJson(tasting: LocalTastingRow): JSONObject = JSONObject().apply {
        put("tastedAt", tasting.tastedAt)
        putNullableValue("rating", tasting.rating)
        putNullableValue("notes", tasting.notes)
        putNullableValue("occasion", tasting.occasion)
        putNullableValue("companions", tasting.companions)
        putNullableValue("wouldRebuy", tasting.wouldRebuy)
    }
}

private fun JSONObject.putNullableValue(key: String, value: Any?) {
    put(key, value ?: JSONObject.NULL)
}

private data class SlotKey(
    val cellarIndex: Int,
    val shelfIndex: Int,
    val compartmentIndex: Int,
    val level: Int,
    val row: SlotRow,
    val column: Int,
)

private data class LocalCellarRow(
    val id: Long,
    val uuid: String,
    val name: String,
    val currency: String,
    val location: String?,
)

private data class LocalCellarSnapshot(
    val uuid: String,
    val name: String,
    val currency: String,
    val location: String?,
    val shelves: List<LocalShelfSnapshot>,
)

private data class LocalCompartmentSnapshot(
    val label: String,
    val sortOrder: Int,
    val levels: List<LevelConfig>,
)

private data class LocalShelfRow(
    val id: Long,
    val name: String,
    val sortOrder: Int,
    val kind: ShelfKind,
)

private data class LocalShelfSnapshot(
    val name: String,
    val sortOrder: Int,
    val kind: ShelfKind,
    val compartments: List<LocalCompartmentSnapshot>,
)

private data class LocalStructureSnapshot(
    val cellars: List<LocalCellarSnapshot>,
    val placements: Map<String, SlotKey>,
)

private data class LocalProducerRow(
    val id: Long,
    val uuid: String,
    val name: String,
    val country: String?,
    val region: String?,
    val website: String?,
    val notes: String?,
)

private data class LocalWineRow(
    val id: Long,
    val uuid: String,
    val producerUuid: String,
    val name: String,
    val color: String,
    val appellation: String?,
    val notes: String?,
    val barcode: String?,
)

private data class LocalVintageRow(
    val id: Long,
    val uuid: String,
    val wineUuid: String,
    val year: Int,
    val sweetness: String?,
    val alcoholPercent: Double?,
    val grapeVarieties: String?,
    val drinkFromYear: Int?,
    val drinkUntilYear: Int?,
    val externalRating: Double?,
    val externalRatingSource: String?,
    val description: String?,
    val referenceUrl: String?,
)

private data class LocalPurchaseRow(
    val id: Long,
    val uuid: String,
    val vintageUuid: String,
    val purchasedAt: String,
    val vendor: String?,
    val unitPrice: Double?,
    val currency: String?,
    val quantity: Int,
    val bottleSizeMl: Int,
    val notes: String?,
)

private data class LocalBottleRow(
    val id: Long,
    val uuid: String,
    val purchaseId: Long,
    val status: String,
    val eventDate: String?,
    val eventRecipient: String?,
    val eventNote: String?,
)

private data class LocalTastingRow(
    val id: Long,
    val uuid: String,
    val bottleId: Long,
    val tastedAt: String,
    val rating: Double?,
    val notes: String?,
    val occasion: String?,
    val companions: String?,
    val wouldRebuy: Boolean?,
)
