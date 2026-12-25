package com.corewatch.companion

import androidx.compose.ui.graphics.Color
import com.corewatch.companion.ui.Accent
import com.corewatch.companion.ui.ActivityOrange
import com.corewatch.companion.ui.BadgeGold
import com.corewatch.companion.ui.BodyPurple
import com.corewatch.companion.ui.FoodGreen
import com.corewatch.companion.ui.HeartRed
import com.corewatch.companion.ui.LinkGreen
import com.corewatch.companion.ui.OxygenBlue
import com.corewatch.companion.ui.SleepPurple
import com.corewatch.companion.ui.contrast
import com.corewatch.companion.ui.readableOn
import com.corewatch.companion.ui.valueParts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    private val tints = listOf(Accent, HeartRed, ActivityOrange, SleepPurple, OxygenBlue, FoodGreen, BodyPurple, BadgeGold, LinkGreen)

    @Test fun `every data colour can be read as text on light and dark pages`() {
        listOf(Color(0xFFF2F2F7), Color.White, Color(0xFF1C1C1E), Color.Black).forEach { back ->
            tints.forEach { t -> assertTrue("$t on $back", contrast(t.readableOn(back), back) >= 4.5f) }
        }
    }

    @Test fun `a colour that is dark enough stays as it is`() {
        assertEquals(Color(0xFFD70036), Color(0xFFD70036).readableOn(Color.White))
    }

    @Test fun `numbers are big and their units small`() {
        assertEquals(listOf("79" to true, " bpm" to false), valueParts("79 bpm"))
        assertEquals(listOf("8" to true, " h " to false, "31" to true, " min" to false), valueParts("8 h 31 min"))
        assertEquals(listOf("111/83" to true, " mmHg" to false), valueParts("111/83 mmHg"))
        assertEquals(listOf("5,240" to true, " steps" to false), valueParts("5,240 steps"))
        assertEquals(listOf("98%" to true), valueParts("98%"))
        assertEquals(listOf("0.03" to true, " km" to false), valueParts("0.03 km"))
    }

    @Test fun `without a number everything is big`() {
        assertEquals(listOf("--" to true), valueParts("--"))
        assertEquals(listOf("None yet" to true), valueParts("None yet"))
    }
}
