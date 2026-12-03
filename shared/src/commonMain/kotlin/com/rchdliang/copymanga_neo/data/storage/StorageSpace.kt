package com.rchdliang.copymanga_neo.data.storage

/** 同一文件系统或站点配额的一次容量读数。 */
data class StorageSpace(val availableBytes: Long, val capacityBytes: Long? = null, val appUsedBytes: Long? = null)
