package com.rchdliang.copymanga_neo.data.novel.portable

import com.rchdliang.copymanga_neo.domain.model.*

/** Cache operations publish only fully validated resources, atomically, under book + volume; mode/owner describe the request source only. */
interface PortableNovelCache {
    val generation: Long
    suspend fun readMetadata(key:String):String?
    suspend fun writeMetadata(key:String,value:String,expectedGeneration:Long)
    suspend fun read(mode:RequestMode,owner:String,path:String,id:String):NovelReadingVolume?
    suspend fun publish(mode:RequestMode,owner:String,path:String,id:String,metadataJson:String,textBytes:ByteArray):NovelReadingVolume
    suspend fun imageWriter(path: String, id: String): NovelImageWriter
    suspend fun writeImage(mode:RequestMode,owner:String,path:String,id:String,url:String,bytes:ByteArray):NovelReadingVolume =
        imageWriter(path, id).write(url, bytes)
    /** Persist explicit user intent independently of text/image completeness. */
    suspend fun markDownloadRequested(mode:RequestMode,owner:String,path:String,id:String)
    suspend fun list():List<NovelCachedVolume>
    suspend fun snapshot(path: String, id: String): CachedNovelSnapshot?
    suspend fun removeVolume(mode:RequestMode,owner:String,path:String,id:String)
    suspend fun removeBook(mode:RequestMode,owner:String,path:String)
    /** Clear browsing metadata and passive reading volumes. Explicit downloads stay on disk. */
    suspend fun clear()
    /** Bytes and volume count eligible for [clear]. */
    suspend fun usage():NovelCacheUsage
}

/** One download batch reuses the verified text and images until its on-disk revision changes. */
fun interface NovelImageWriter {
    suspend fun write(url: String, bytes: ByteArray): NovelReadingVolume
}

data class CachedNovelSnapshot(val info: NovelCachedVolume, val reading: NovelReadingVolume)
