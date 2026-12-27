// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.integration

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/** The launcher, known by its signing certificate, so that another app taking its name gets nothing. */
object Escale {
    private const val PACKAGE = "local.escale.android"
    private const val CERTIFICATE = "0528e1980a28b450ad8877fe5e06f810c4b937f0e3e0851caf1d5689eebbac2f"

    /**
     * @param caller from the system, which has checked that it belongs to the calling process. A debug build answers
     * the debug launcher signed with its own key too.
     */
    fun isCaller(context: Context, caller: String?): Boolean {
        val packages = context.packageManager
        val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        return when (caller) {
            PACKAGE -> packages.hasSigningCertificate(PACKAGE, CERTIFICATE.hexToByteArray(), PackageManager.CERT_INPUT_SHA256)
            "$PACKAGE.debug" -> debug && packages.checkSignatures(context.packageName, caller) == PackageManager.SIGNATURE_MATCH
            else -> false
        }
    }
}
