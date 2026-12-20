package com.eth3rain.customtailoring.data.local

import com.eth3rain.customtailoring.domain.FlowModule
import com.eth3rain.customtailoring.domain.TailoringRecord
import com.eth3rain.customtailoring.domain.UserProfile
import com.eth3rain.customtailoring.domain.startModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 记录仓库。每条记录存为一个 JSON 文件，保存在应用私有目录 records/ 下。
 * 数据量很小，直接全量驻留内存，写入时先写临时文件再改名。
 */
class RecordRepository(
    recordsDir: File,
    private val json: Json,
    private val account: AccountRepository? = null,
) {
    private val dir = recordsDir.apply { mkdirs() }

    /** 应用私有根目录，删除照片时只允许删这个目录下的文件。 */
    private val filesRootPath: String = dir.parentFile?.canonicalPath ?: dir.canonicalPath

    private val mutex = Mutex()

    private val _records = MutableStateFlow<List<TailoringRecord>>(emptyList())

    /** 按更新时间倒序。 */
    private fun TailoringRecord.visibleTo(owner: String?) = humanetOwner == null || humanetOwner == owner

    val records: StateFlow<List<TailoringRecord>> = if (account == null) _records.asStateFlow() else
        combine(_records, account.state) { all, current ->
            all.filter { it.visibleTo(current.recordOwner) }
        }.stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Eagerly, emptyList())

    private var loaded = false

    private val serializer = TailoringRecord.serializer()

    suspend fun ensureLoaded() {
        account?.ensureLoaded()
        mutex.withLock {
            if (!loaded) {
                _records.value = dir.listFiles { f -> f.isFile && f.extension == "json" }
                    .orEmpty()
                    .mapNotNull { file ->
                        runCatching { json.decodeFromString(serializer, file.readText()) }.getOrNull()
                    }
                    .sortedByDescending { it.updatedAt }
                loaded = true
            }
        }
    }

    suspend fun get(id: String): TailoringRecord? {
        ensureLoaded()
        return _records.value.firstOrNull { it.id == id && it.visibleTo(account?.state?.value?.recordOwner) }
    }

    suspend fun latest(): TailoringRecord? {
        ensureLoaded()
        return _records.value.firstOrNull { it.visibleTo(account?.state?.value?.recordOwner) }
    }

    /**
     * 新建一条空记录，属于 [module]。选照片是量体的第一步，所以新记录默认属于量体。
     */
    suspend fun create(module: FlowModule = FlowModule.MEASURE): TailoringRecord {
        val now = System.currentTimeMillis()
        return save(TailoringRecord(id = UUID.randomUUID().toString(), createdAt = now, module = module))
    }

    /**
     * 从 [sourceId] 这条记录开出 [module] 的新对话，用的是它的体型。
     * [keepGarment] 为真时把它的版型一起带过去（从制版接着去试穿）。
     * [garmentPhotos] 是开始前用户传的衣服照片。
     * 原来的记录已经删了，或者它里面没有要用的数据时，返回 null。
     */
    suspend fun startModule(
        module: FlowModule,
        sourceId: String,
        userProfile: UserProfile,
        keepGarment: Boolean = false,
        garmentPhotos: List<String> = emptyList(),
    ): TailoringRecord? {
        if (garmentPhotos.isEmpty() || garmentPhotos.any { it.isBlank() }) return null
        val source = get(sourceId) ?: return null
        val started = source.startModule(module, UUID.randomUUID().toString(), System.currentTimeMillis(), userProfile, keepGarment, garmentPhotos)
        return started?.let { save(it) }
    }

    suspend fun save(record: TailoringRecord): TailoringRecord {
        val owner = if (record.measurements?.fromHumanet == true) record.humanetOwner ?: account?.state?.value?.recordOwner
            else record.humanetOwner
        val stamped = record.copy(updatedAt = System.currentTimeMillis(), humanetOwner = owner)
        mutex.withLock {
            writeLocked(stamped)
            _records.value = (_records.value.filterNot { it.id == stamped.id } + stamped)
                .sortedByDescending { it.updatedAt }
        }
        return stamped
    }

    suspend fun rename(id: String, name: String) {
        get(id)?.let { save(it.copy(name = name.trim())) }
    }

    /** 删除记录及其引用的图片文件（量体照片、参考图、勾勒图）。别的记录还在用的不删。 */
    suspend fun delete(id: String) {
        mutex.withLock {
            val target = _records.value.firstOrNull { it.id == id && it.visibleTo(account?.state?.value?.recordOwner) }
            if (target == null) return
            val stillUsed = _records.value.filter { it.id != id }.flatMap(::imagePaths).toSet()
            imagePaths(target).filter { it !in stillUsed }.forEach(::deletePrivateFile)
            dir.resolve("$id.json").delete()
            _records.value = _records.value.filterNot { it.id == id }
        }
    }

    /** 一条记录引用到的全部图片：量体照片、开始前传的衣服照片，加上对话里发过的参考图和勾勒图（制版结果和消息里各记了一份）。 */
    private fun imagePaths(record: TailoringRecord): List<String> =
        record.photoPaths + record.garmentPhotoPaths + record.pattern?.spec?.referencePhotoPaths.orEmpty() +
            record.flow?.messages.orEmpty().flatMap { it.imagePaths }

    private fun deletePrivateFile(path: String) {
        runCatching {
            File(path).takeIf { it.canonicalPath.startsWith(filesRootPath) }?.delete()
        }
    }

    private fun writeLocked(record: TailoringRecord) {
        val target = dir.resolve("${record.id}.json")
        val tmp = dir.resolve("${record.id}.json.tmp")
        tmp.writeText(json.encodeToString(serializer, record))
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) tmp.delete()
        }
    }
}
