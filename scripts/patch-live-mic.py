from pathlib import Path
import re

p = Path('app/src/main/java/mg/appmada/rhaystudio/MainActivity.java')
s = p.read_text(encoding='utf-8')
orig = s

if 'import android.media.AudioManager;' not in s:
    s = s.replace('import android.media.AudioFormat;\n', 'import android.media.AudioFormat;\nimport android.media.AudioManager;\n')

s = s.replace('        private volatile boolean monitorEnabled;\n        private volatile float monitorGain = 0.90f;\n',
              '        private volatile boolean monitorEnabled;\n        private volatile boolean recordingCapture;\n        private volatile float monitorGain = 0.90f;\n')

pattern = re.compile(r'''        /\*\*\n         \* Native direct monitoring switch\.[\s\S]*?        @JavascriptInterface\n        public void monitorGain''')
replacement = '''        /**\n         * Micro Live : ouvre le moteur natif même sans enregistrement de piste.\n         * Le PCM micro est joué comme USAGE_MEDIA pour être capturable par un\n         * enregistreur d'écran utilisant AudioPlaybackCapture.\n         */\n        @JavascriptInterface\n        public void monitorSet(boolean enabled) {\n            synchronized (micLock) {\n                monitorEnabled = enabled;\n                if (enabled) {\n                    if (!micGranted()) {\n                        askMic();\n                        return;\n                    }\n                    if (!micRunning) {\n                        String error = startMicEngineLocked();\n                        if (!error.isEmpty()) {\n                            monitorEnabled = false;\n                            return;\n                        }\n                    }\n                    ensureMonitorTrackLocked();\n                } else {\n                    stopMonitorTrackLocked();\n                    if (!recordingCapture) {\n                        stopMicLocked();\n                    }\n                }\n            }\n        }\n\n        @JavascriptInterface\n        public void monitorGain'''
s, n = pattern.subn(replacement, s, count=1)
assert n == 1, 'monitorSet block not patched'

pattern = re.compile(r'''        @JavascriptInterface\n        public String micStart\(\) \{[\s\S]*?\n        \}\n\n        private void ensureMonitorTrackLocked\(\) \{''')
replacement = '''        @JavascriptInterface\n        public String micStart() {\n            synchronized (micLock) {\n                if (!micGranted()) {\n                    askMic();\n                    return "ERR:permission_microphone";\n                }\n                recordingCapture = true;\n                micQueue.reset();\n                if (micRunning) {\n                    return "";\n                }\n                String error = startMicEngineLocked();\n                if (!error.isEmpty()) {\n                    recordingCapture = false;\n                }\n                return error;\n            }\n        }\n\n        private String startMicEngineLocked() {\n            int bufferSize = 0;\n            for (int rate : SAMPLE_RATES) {\n                int candidate = AudioRecord.getMinBufferSize(rate,\n                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);\n                if (candidate > 0) {\n                    sampleRate = rate;\n                    bufferSize = Math.max(candidate * 2, 8192);\n                    break;\n                }\n            }\n            if (bufferSize == 0) {\n                return "ERR:microphone_non_disponible";\n            }\n\n            try {\n                audioRecord = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,\n                        sampleRate, AudioFormat.CHANNEL_IN_MONO,\n                        AudioFormat.ENCODING_PCM_16BIT, bufferSize);\n                if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {\n                    audioRecord.release();\n                    audioRecord = null;\n                    return "ERR:initialisation_microphone";\n                }\n                audioRecord.startRecording();\n                micRunning = true;\n                if (monitorEnabled) {\n                    ensureMonitorTrackLocked();\n                }\n                final int chunkSize = Math.max(640,\n                        Math.min(1920, Math.max(1, sampleRate / 100) * 2));\n                micThread = new Thread(() -> readMicrophone(chunkSize), "RhayMicrophone");\n                micThread.setPriority(Thread.MAX_PRIORITY);\n                micThread.start();\n                return "";\n            } catch (RuntimeException error) {\n                stopMicLocked();\n                return errorMessage(error);\n            }\n        }\n\n        private void ensureMonitorTrackLocked() {'''
s, n = pattern.subn(replacement, s, count=1)
assert n == 1, 'micStart block not patched'

old = '''                AudioAttributes attributes = new AudioAttributes.Builder()\n                        .setUsage(AudioAttributes.USAGE_MEDIA)\n                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)\n                        .build();'''
new = '''                AudioAttributes.Builder attributesBuilder = new AudioAttributes.Builder()\n                        .setUsage(AudioAttributes.USAGE_MEDIA)\n                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH);\n                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {\n                    attributesBuilder.setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL);\n                    AudioManager audioManager = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);\n                    if (audioManager != null) {\n                        audioManager.setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL);\n                    }\n                }\n                AudioAttributes attributes = attributesBuilder.build();'''
assert old in s, 'AudioAttributes block not found'
s = s.replace(old, new, 1)

old = '''                if (count > 0) {\n                    synchronized (micQueue) {\n                        micQueue.write(buffer, 0, count);\n                    }\n                    if (monitorEnabled) {'''
new = '''                if (count > 0) {\n                    if (recordingCapture) {\n                        synchronized (micQueue) {\n                            micQueue.write(buffer, 0, count);\n                        }\n                    }\n                    if (monitorEnabled) {'''
assert old in s, 'readMicrophone queue block not found'
s = s.replace(old, new, 1)

old = '''        @JavascriptInterface\n        public String micStop() {\n            synchronized (micLock) {\n                stopMicLocked();\n            }\n            return micPull();\n        }'''
new = '''        @JavascriptInterface\n        public String micStop() {\n            synchronized (micLock) {\n                recordingCapture = false;\n                if (!monitorEnabled) {\n                    stopMicLocked();\n                }\n            }\n            return micPull();\n        }'''
assert old in s, 'micStop block not found'
s = s.replace(old, new, 1)

old = '''        private void stopMicLocked() {\n            micRunning = false;'''
new = '''        private void stopMicLocked() {\n            micRunning = false;\n            recordingCapture = false;'''
assert old in s, 'stopMicLocked block not found'
s = s.replace(old, new, 1)

assert s != orig
assert 'setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)' in s
assert 'if (recordingCapture)' in s
assert 'String error = startMicEngineLocked()' in s
p.write_text(s, encoding='utf-8')
print('Micro Live native patch applied')
