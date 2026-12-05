package com.droidexplorer.storage.network

import com.droidexplorer.storage.api.StorageItem

/** A spot on some [RemoteClient]; [prefix] turns [path] back into the path the UI uses ("" for the device, "net://id" for a server). */
internal class Place(val fs: RemoteClient, val path: String, val prefix: String) {
    val name: String get() = NetPath.name(path)
    val full: String get() = prefix + path
    fun child(childName: String) = Place(fs, NetPath.child(path, childName), prefix)
    fun parent() = Place(fs, NetPath.parent(path), prefix)
    fun item(e: RemoteEntry) = StorageItem(full, name, e.isDirectory, e.size, e.modifiedMillis, name.startsWith("."))
}
