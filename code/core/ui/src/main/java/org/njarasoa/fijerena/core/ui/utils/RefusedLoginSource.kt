package org.njarasoa.fijerena.core.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.njarasoa.fijerena.core.network.provider.ProviderEntity
import org.njarasoa.fijerena.core.network.provider.ProviderRepository
import org.njarasoa.fijerena.core.network.provider.RefusedLogins

/**
 * A source for the refused login pop-up. [quickConnect]: a Jellyfin source with no password, which
 * an admin signs in again with Quick Connect, not with a password.
 */
data class RefusedLogin(
    val source: ProviderEntity,
    val quickConnect: Boolean,
)

/** The source for each app's refused password pop-up ([RefusedLogins]), or null. */
@Composable
fun refusedLoginSource(): RefusedLogin? {
    val context = LocalContext.current
    val id by RefusedLogins.first.collectAsStateWithLifecycle(initialValue = null)
    val refusedLogin by produceState<RefusedLogin?>(null, id) {
        value =
            id?.let { refused ->
                val repository = ProviderRepository(context.applicationContext)
                // A source deleted since: nothing to show.
                val source = repository.getProviderById(refused)
                if (source == null) {
                    RefusedLogins.dismiss(refused)
                    null
                } else {
                    val noPassword = withContext(Dispatchers.IO) { repository.getPassword(source.id).isNullOrEmpty() }
                    RefusedLogin(source, quickConnect = source.type == "JELLYFIN" && noPassword)
                }
            }
    }
    return refusedLogin?.takeIf { it.source.id == id }
}
