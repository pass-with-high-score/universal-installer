package app.pwhs.universalinstaller.update

import android.content.Context

/**
 * Open-source builds use the `:updater` GitHub release checker and never ship Play Services.
 * Keep the signature identical to the `play` flavor factory.
 */
fun createInAppUpdateManager(context: Context): InAppUpdateManager = NoOpInAppUpdateManager
