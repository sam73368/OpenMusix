/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.library

import platform.Foundation.NSUserDefaults

class UserDefaultsStorage(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : KeyValueStorage {
    override fun get(key: String): String? = defaults.stringForKey(key)

    override fun set(
        key: String,
        value: String,
    ) {
        defaults.setObject(value, forKey = key)
    }
}
