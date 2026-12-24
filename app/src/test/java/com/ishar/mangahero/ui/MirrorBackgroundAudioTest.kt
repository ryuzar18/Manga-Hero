package com.ishar.mangahero.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Field
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowMediaPlayer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MirrorBackgroundAudioTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var audio: MirrorBackgroundAudio? = null

    @After
    fun tearDown() {
        audio?.close()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowMediaPlayer.resetStaticState()
    }

    @Test
    fun disabledOrNotMirroringDoesNotCreatePlayer() {
        installMediaProvider()
        audio = MirrorBackgroundAudio(context)
        audio!!.update(enabled = true, mirroring = false, foreground = true)
        audio!!.update(enabled = true, mirroring = true, foreground = false)
        drain()
        assertNull(playerOf(audio!!))
    }

    @Test
    fun startsLoopingPlayerWithAttributesAndDoesNotChangeSystemVolume() {
        installMediaProvider()
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val systemVolume = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio = MirrorBackgroundAudio(context)
        audio!!.update(enabled = true, mirroring = true, foreground = true)
        drain()

        val player = playerOf(audio!!)
        assertNotNull(player)
        val shadow = Shadows.shadowOf(player!!)
        assertTrue(shadow.isReallyPlaying)
        assertTrue(player.isLooping)
        assertEquals(AudioAttributes.USAGE_MEDIA, shadow.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_MUSIC, shadow.audioAttributes.contentType)
        assertEquals(systemVolume, manager.getStreamVolume(AudioManager.STREAM_MUSIC))

        audio!!.update(enabled = true, mirroring = true, foreground = true)
        drain()
        assertSame(player, playerOf(audio!!))
    }

    @Test
    fun disablingLeavingForegroundAndCloseReleasePlayer() {
        installMediaProvider()
        audio = MirrorBackgroundAudio(context)
        audio!!.update(true, true, true)
        drain()
        val first = playerOf(audio!!)
        assertNotNull(first)

        audio!!.update(true, true, false)
        drain()
        assertNull(playerOf(audio!!))
        assertEquals(ShadowMediaPlayer.State.END, Shadows.shadowOf(first!!).state)

        audio!!.update(true, true, true)
        drain()
        val second = playerOf(audio!!)
        assertNotNull(second)
        audio!!.close()
        drain()
        assertNull(playerOf(audio!!))
        assertEquals(ShadowMediaPlayer.State.END, Shadows.shadowOf(second!!).state)
    }

    @Test
    fun transientFocusLossPausesAndRepeatedUpdateDoesNotRestartThenGainResumes() {
        installMediaProvider()
        audio = MirrorBackgroundAudio(context)
        audio!!.update(true, true, true)
        drain()
        val player = playerOf(audio!!)
        assertNotNull(player)
        focusChangeMethod.invoke(audio, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(Shadows.shadowOf(player!!).isReallyPlaying)

        audio!!.update(true, true, true)
        drain()
        assertSame(player, playerOf(audio!!))
        assertFalse(Shadows.shadowOf(player).isReallyPlaying)

        focusChangeMethod.invoke(audio, AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(Shadows.shadowOf(player).isReallyPlaying)
    }

    @Test
    fun permanentFocusLossCanRecoverAfterTurningOffAndOn() {
        installMediaProvider()
        audio = MirrorBackgroundAudio(context)
        audio!!.update(true, true, true)
        drain()
        val first = playerOf(audio!!)
        assertNotNull(first)
        focusChangeMethod.invoke(audio, AudioManager.AUDIOFOCUS_LOSS)
        assertSame(first, playerOf(audio!!))
        assertFalse(Shadows.shadowOf(first!!).isReallyPlaying)

        audio!!.update(true, true, false)
        drain()
        audio!!.update(true, true, true)
        drain()
        val second = playerOf(audio!!)
        assertNotNull(second)
        assertTrue(first !== second)
        assertTrue(Shadows.shadowOf(second!!).isReallyPlaying)
    }

    @Test
    fun duckingLowersVolumeAndGainRestoresIt() {
        installMediaProvider()
        audio = MirrorBackgroundAudio(context)
        audio!!.update(true, true, true)
        drain()
        val player = playerOf(audio!!)
        assertNotNull(player)
        val shadow = Shadows.shadowOf(player!!)
        focusChangeMethod.invoke(audio, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(0.2f, shadow.leftVolume, 0.001f)
        assertEquals(0.2f, shadow.rightVolume, 0.001f)
        focusChangeMethod.invoke(audio, AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(1f, shadow.leftVolume, 0.001f)
        assertEquals(1f, shadow.rightVolume, 0.001f)
    }

    private fun installMediaProvider() {
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(118753, 0) }
    }

    private fun drain() = ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

    private fun playerOf(instance: MirrorBackgroundAudio): MediaPlayer? =
        playerField.get(instance) as MediaPlayer?

    private companion object {
        val playerField: Field = MirrorBackgroundAudio::class.java
            .getDeclaredField("player")
            .apply { isAccessible = true }
        val focusChangeMethod = MirrorBackgroundAudio::class.java
            .getDeclaredMethod("handleFocusChange", Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
    }
}
