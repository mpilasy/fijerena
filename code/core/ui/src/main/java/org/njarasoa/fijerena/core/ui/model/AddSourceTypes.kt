package org.njarasoa.fijerena.core.ui.model

import org.njarasoa.fijerena.core.player.domain.ProviderType

/**
 * The types Add Source offers. [ProviderType.LOCAL] is offered on phones only, in every build.
 * The type of a source being edited ([editedType]) is always kept, so an existing source stays editable.
 */
fun addSourceTypes(
    isTv: Boolean,
    editedType: ProviderType? = null,
): List<ProviderType> = ProviderType.entries.filter { type -> type == editedType || !(isTv && type == ProviderType.LOCAL) }
