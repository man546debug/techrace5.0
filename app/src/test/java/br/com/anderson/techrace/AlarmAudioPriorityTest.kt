package br.com.anderson.techrace

import android.content.Context
import android.media.AudioManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class AlarmAudioPriorityTest {
    private fun manager()=RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE) as AudioManager
    @Test fun twoHundredPercentUsesSixDbAndNeverExceedsPlayerUnity() {
        assertEquals(0f,AlarmGain.playerVolume(0),0f)
        assertEquals(.5f,AlarmGain.playerVolume(50),0f)
        assertEquals(1f,AlarmGain.playerVolume(100),0f)
        assertEquals(1f,AlarmGain.playerVolume(200),0f)
        assertEquals(0,AlarmGain.boostMillibels(100))
        assertEquals(352,AlarmGain.boostMillibels(150))
        assertEquals(602,AlarmGain.boostMillibels(200))
    }
    @Test fun musicDuckAndAlarmBoostAreTemporaryAndEndIsIdempotent() {
        val audio=manager(); audio.setStreamVolume(AudioManager.STREAM_MUSIC,10,0); audio.setStreamVolume(AudioManager.STREAM_ALARM,2,0)
        val priority=AlarmAudioPriority(audio)
        priority.begin(true,true)
        assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),audio.getStreamVolume(AudioManager.STREAM_ALARM))
        priority.end(); priority.end()
        assertEquals(10,audio.getStreamVolume(AudioManager.STREAM_MUSIC)); assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }
    @Test fun userVolumeChangeDuringAlertIsPreserved() {
        val audio=manager(); audio.setStreamVolume(AudioManager.STREAM_MUSIC,10,0); audio.setStreamVolume(AudioManager.STREAM_ALARM,2,0)
        val priority=AlarmAudioPriority(audio); priority.begin(true,true)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,5,0); audio.setStreamVolume(AudioManager.STREAM_ALARM,3,0)
        priority.end()
        assertEquals(5,audio.getStreamVolume(AudioManager.STREAM_MUSIC)); assertEquals(3,audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }
    @Test fun normalVolumeAndDuckDisabledDoNotChangeAnyStream() {
        val audio=manager(); audio.setStreamVolume(AudioManager.STREAM_MUSIC,10,0); audio.setStreamVolume(AudioManager.STREAM_ALARM,2,0)
        val priority=AlarmAudioPriority(audio); priority.begin(false,false); priority.end()
        assertEquals(10,audio.getStreamVolume(AudioManager.STREAM_MUSIC)); assertEquals(2,audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }
}
