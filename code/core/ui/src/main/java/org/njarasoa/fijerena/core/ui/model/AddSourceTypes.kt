package org.njarasoa.fijerena.core.ui.model

import org.njarasoa.fijerena.core.player.domain.ProviderType

/** Source types that cannot play in release builds yet: SMB still has no Media3 DataSource. */
private val DEV_ONLY_SOURCE_TYPES = setOf(ProviderType.SMB)

/** Source types that belong to phones only and are never offered on Android TV. */
private val PHONE_ONLY_SOURCE_TYPES = setOf(ProviderType.LOCAL)

/**
 * The types Add Source offers: [ProviderType.LOCAL] is available on phones (including release
 * builds) and never offered on Android TV; [ProviderType.SMB] stays debug-only until its
 * DataSource is built. The type of a source being edited ([editedType]) is always kept so an
 * existing source remains editable.
 */
fun addSourceTypes(
    debugBuild: Boolean,
    editedType: ProviderType? = null,
    isTv: Boolean = false,
): List<ProviderType> =
    ProviderType.entries.filter { type ->
        type == editedType ||
            ((debugBuild || type !in DEV_ONLY_SOURCE_TYPES) && (!isTv || type !in PHONE_ONLY_SOURCE_TYPES))
    }
