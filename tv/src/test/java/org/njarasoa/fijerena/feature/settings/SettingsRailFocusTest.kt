package org.njarasoa.fijerena.feature.settings

import org.junit.Test
import org.junit.runner.RunWith
import org.njarasoa.fijerena.testing.SettingsFixture
import org.njarasoa.fijerena.testing.SettingsFocusTest
import org.njarasoa.fijerena.testing.down
import org.njarasoa.fijerena.testing.up
import org.robolectric.RobolectricTestRunner

/**
 * TV Settings → the rail of groups (`scripts/focus-walks/settings.txt`, its first lines): the search
 * field, then the groups an Admin and a grown-up see, in order (a child has no Settings). Settings
 * opens on Your Profile. Up and Down never leave the rail.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsRailFocusTest : SettingsFocusTest() {
    @Test
    fun `an Admin sees Your Profile, the Admin sections and About`() {
        open(SettingsFixture.ADMIN)
        walk.assertFocused("Your Profile")
        walk.run(
            // The "Admin" heading over the sections is not a focus stop.
            down("Profiles"),
            down("Parental Controls"),
            down("This Device"),
            down("Sources & Guide"),
            down("Sync & Backup"),
            down("About"),
            // Down at the end of the rail stays put.
            down("About"),
            up("Sync & Backup"),
            up("Sources & Guide"),
            up("This Device"),
            up("Parental Controls"),
            up("Profiles"),
            up("Your Profile"),
            // Search tops the rail, above Your Profile; Up there stays put.
            up("Search Settings"),
            up("Search Settings"),
            down("Your Profile"),
        )
    }

    @Test
    fun `a grown-up sees its own page and About`() {
        open(SettingsFixture.GUEST)
        walk.assertFocused("Your Profile")
        walk.run(
            // No Admin.
            down("About"),
            down("About"),
            up("Your Profile"),
            up("Search Settings"),
            up("Search Settings"),
        )
    }
}
