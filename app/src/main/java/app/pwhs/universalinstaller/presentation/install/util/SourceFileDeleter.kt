package app.pwhs.universalinstaller.presentation.install.util

import android.content.Context
import android.net.Uri
import android.widget.Toast
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

object SourceFileDeleter {

    fun deleteSourceFile(context: Context, uri: Uri): Boolean {
        val realSource = AppCacheManager.resolveOriginalSourceForStaged(uri)
        if (realSource != null) {
            // Remove our staged cache copy, then delete the user's real external APK file.
            app.pwhs.core.util.SourceFileDeleter.deleteSourceFile(context, uri)
            val deleted = app.pwhs.core.util.SourceFileDeleter.deleteSourceFile(context, realSource)
            if (deleted) {
                AppCacheManager.forgetStagedSource(uri)
            }
            Timber.d("Deleted staged=$uri, realSource=$realSource, success=$deleted")
            return deleted
        }
        return app.pwhs.core.util.SourceFileDeleter.deleteSourceFile(context, uri)
    }


    suspend fun deleteSourceFileAndWarn(context: Context, uri: Uri) {
        if (deleteSourceFile(context, uri)) {
            Timber.d("Deleted source file: $uri")
            return
        }
        withContext(Dispatchers.Main) {
            Toast.makeText(
                context,
                context.getString(R.string.install_delete_source_failed),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
