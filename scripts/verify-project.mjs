import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { createHash } from 'node:crypto';
import vm from 'node:vm';

const htmlPath = 'app/src/main/assets/index.html';
const html = readFileSync(htmlPath, 'utf8');
const rootHtml = readFileSync('index.html', 'utf8');
const scriptStart = html.indexOf('<script>') + 8;
const scriptEnd = html.lastIndexOf('</script>');

assert.ok(scriptStart >= 8 && scriptEnd > scriptStart, 'script principal introuvable');
new vm.Script(html.slice(scriptStart, scriptEnd), { filename: 'index.html' });

assert.match(html, /id="newProjectBtn"[^>]*>＋ Nouveau projet/);
assert.doesNotMatch(html, /id="openProjectBtn"/);
assert.match(html, /function createNewProject\(\)/);
assert.match(html, /eco:true/);
assert.match(html, /function connectEcoReverb\(/);
assert.match(html, /function rackLatencySec\(/);
assert.match(html, /function routeLatencySec\(/);
assert.match(html, /var ECO=\(ac===ctx&&S\.eco\)/);
assert.match(html, /LITE\?"none":"4x"/);
assert.match(html, /function fadersLocked\(\)/);
assert.match(html, /safeScroll:false/);
assert.match(html, /id="fxSelectAll"/);
assert.match(html, /id="fxDeselectAll"/);
assert.match(html, /Commencer le mastering/);
assert.match(html, /Activer les effets du rack mastering/);
assert.match(html, /id="mLockFaders"/);
assert.match(html, /application\/x-rhay-project/);
assert.match(html, /function f0Track\(buf,fullLength\)/);
assert.match(html, /id="tnKey"/);
assert.match(html, /id="tnScale"/);
assert.match(html, /knob\("Dose Auto-Tune","fxTune"/);
assert.match(html, /id="tnApply"/);
assert.match(html, /Auto-Tune manuel/);
assert.match(html, /var tuned=tuneBuffer/);
assert.match(html, /lim=1\.05/);
assert.match(html, /octaveRatio<\.88\|\|octaveRatio>1\.14/);
assert.doesNotMatch(html, /id="tnAnalyze"/);
assert.match(html, /function sanitizePan\(p\)/);
assert.match(html, /pan:sanitizePan\(t\.pan\)/);
assert.match(html, /fx:false,voice:/);
assert.match(html, /sw:\{eq:false,comp:false,sat:false,width:false,reverb:false,delay:false,rider:false,dynEq:false,tape:false,duck:false\}/);
assert.match(html, /safe=pre\|\|b/);
assert.match(html, /o\.sw\.width=false/);
assert.match(html, /id="pjSave"[^>]*>💾 Enregistrer dans l’app/);
assert.doesNotMatch(html, /id="pjSaveAs"/);
const trackGraph = html.slice(html.indexOf('function buildTrackGraph('), html.indexOf('function computeAudible('));
assert.doesNotMatch(trackGraph, /createChannelSplitter|createChannelMerger/);
assert.doesNotMatch(trackGraph, /fb\.connect/);
const micGraph = html.slice(html.indexOf('function buildMicChain('), html.indexOf('function buildMonitorChain('));
assert.doesNotMatch(micGraph, /pres\.connect\(exBp\)|exG\.connect/);
const monitorGraph = html.slice(html.indexOf('function buildMonitorChain('), html.indexOf('function connectEcoReverb('));
assert.doesNotMatch(monitorGraph, /createDelay|fb\.connect|monDelayMs/);
const ecoReverb = html.slice(html.indexOf('function connectEcoReverb('), html.indexOf('function buildTrackGraph('));
assert.doesNotMatch(ecoReverb, /fb\.connect/);
const masterGraph = html.slice(html.indexOf('function buildMasterProcessing('), html.indexOf('function scheduleClip('));
assert.doesNotMatch(masterGraph, /createChannelSplitter|createChannelMerger/);
const projectSave = html.slice(html.indexOf('function saveCurrentProjectRobust('), html.indexOf('function readSlice('));
assert.doesNotMatch(projectSave, /writeProjectNative|writeHandleFully|showSaveFilePicker/);
assert.doesNotMatch(html, /function exportOpus\(/);
assert.doesNotMatch(html, /data-f="opus"/);

// Test DSP simple : La4 légèrement haut doit revenir près de 440 Hz, sans octave.
const tunerCode = html.slice(html.indexOf('function detectF0('), html.indexOf('/* ---- Denoise'));
const tunerVm = vm.createContext({ Float32Array, Math });
vm.runInContext(tunerCode, tunerVm);
class TestBuffer {
  constructor(channels, length, sampleRate) {
    this.numberOfChannels = channels; this.length = length; this.sampleRate = sampleRate;
    this.duration = length / sampleRate; this.channels = Array.from({ length: channels }, () => new Float32Array(length));
  }
  getChannelData(channel) { return this.channels[channel]; }
  copyToChannel(data, channel) { this.channels[channel].set(data); }
}
const testRate = 48000, testInput = new TestBuffer(1, testRate, testRate), testData = testInput.getChannelData(0);
for (let i = 0; i < testData.length; i++) {
  const time = i / testRate, edge = Math.min(1, i / 800, (testData.length - i - 1) / 800);
  testData[i] = edge * (.32 * Math.sin(2 * Math.PI * 445 * time) + .08 * Math.sin(2 * Math.PI * 890 * time));
}
const testContext = { createBuffer: (channels, length, sampleRate) => new TestBuffer(channels, length, sampleRate) };
const tunedTest = tunerVm.tuneBuffer(testContext, testInput, { force: 1, speed: .45, key: 0, scale: 'maj' });
const tunedPitch = tunerVm.medianF0(tunerVm.f0Track(tunedTest, true));
assert.notEqual(tunedTest, testInput, 'Auto-Tune manuel non appliqué au signal stable');
assert.ok(tunedPitch > 435 && tunedPitch < 445, `hauteur corrigée anormale: ${tunedPitch}`);

const digest = value => createHash('sha256').update(value).digest('hex');
assert.equal(digest(rootHtml), digest(html), 'index.html racine différent de l’asset Android');

for (const density of ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi']) {
  assert.ok(existsSync(`app/src/main/res/mipmap-${density}/ic_launcher.png`), `icône ${density} absente`);
  assert.ok(existsSync(`app/src/main/res/mipmap-${density}/ic_launcher_round.png`), `icône ronde ${density} absente`);
}
assert.ok(existsSync('app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml'));
assert.ok(existsSync('app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml'));

const gradle = readFileSync('app/build.gradle', 'utf8');
assert.match(gradle, /versionCode 51009/);
assert.match(gradle, /versionName '5\.10\.9'/);
assert.match(gradle, /applicationId 'mg\.appmada\.rhaystudio\.v5'/);

const activity = readFileSync('app/src/main/java/mg/appmada/rhaystudio/MainActivity.java', 'utf8');
assert.match(activity, /MediaStore\.Files\.getContentUri/);
assert.match(activity, /safeMime\.startsWith\("audio\/"\)/);

console.log('Rhay Studio 5.10.9: vérifications statiques réussies.');
