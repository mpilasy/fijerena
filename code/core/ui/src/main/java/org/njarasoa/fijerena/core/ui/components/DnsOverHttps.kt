package org.njarasoa.fijerena.core.ui.components

import org.njarasoa.fijerena.core.player.network.DohService
import org.njarasoa.fijerena.core.ui.R
import org.njarasoa.fijerena.core.ui.utils.UiText

/**
 * The name of a DNS over HTTPS service: "Off", the service's own name, or "Custom". The same on
 * the TV and phone pickers and in Device Info, which never shows the Custom address.
 */
fun dohServiceText(service: DohService): UiText =
    when (service) {
        DohService.OFF -> UiText.StringResource(R.string.common_off)
        DohService.CUSTOM -> UiText.StringResource(R.string.common_custom)
        else -> UiText.DynamicString(service.brand.orEmpty())
    }
