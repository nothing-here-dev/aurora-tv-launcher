package com.aurora.launcher

import android.content.Context
import android.provider.Settings

object AdGuardHelper {
    private const val ADGUARD_HOST = "dns.adguard-dns.com"

    fun isAdGuardEnabled(context: Context): Boolean {
        val mode = Settings.Global.getString(context.contentResolver, "private_dns_mode")
        val host = Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        return mode == "hostname" && host == ADGUARD_HOST
    }

    fun setAdGuardDns(context: Context, enable: Boolean): Boolean = try {
        val resolver = context.contentResolver
        if (enable) {
            Settings.Global.putString(resolver, "private_dns_mode", "hostname")
            Settings.Global.putString(resolver, "private_dns_specifier", ADGUARD_HOST)
        } else {
            Settings.Global.putString(resolver, "private_dns_mode", "off")
        }
        true
    } catch (_: SecurityException) {
        false
    }
}
