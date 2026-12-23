package com.gormeasistani.robotics

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gormeasistani.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Gerçek anahtar, ağ isteği veya kamera açmadan kullanıcı onayı ve anahtar ömrü. */
@RunWith(AndroidJUnit4::class)
class RoboticsLiveScreenTest {
    @get:Rule val compose = createAndroidComposeRule<RoboticsLiveActivity>()

    @Test fun startRequiresBothKeyAndConsent() {
        val start = compose.activity.getString(R.string.robotics_start)
        val key = compose.activity.getString(R.string.robotics_api_key)
        val consent = compose.activity.getString(R.string.robotics_consent)
        compose.onNodeWithText(start).assertIsNotEnabled()
        compose.onNodeWithText(key).performTextInput("not-a-real-key")
        compose.onNodeWithText(start).assertIsNotEnabled()
        compose.onNodeWithText(consent).performScrollTo().performClick()
        compose.onNodeWithText(start).assertIsEnabled()
    }

    @Test fun backgroundingClearsEnteredKey() {
        val key = compose.activity.getString(R.string.robotics_api_key)
        val start = compose.activity.getString(R.string.robotics_start)
        compose.onNodeWithText(key).performTextInput("not-a-real-key")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText(key).assertTextEquals(key, "")
        compose.onNodeWithText(start).assertIsNotEnabled()
    }
}
