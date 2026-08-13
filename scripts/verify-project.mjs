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
assert.match(html, /octaveRatio<\.78\|\|octaveRatio>1\.28/);
assert.doesNotMatch(html, /function exportOpus\(/);
assert.doesNotMatch(html, /data-f="opus"/);

const digest = value => createHash('sha256').update(value).digest('hex');
assert.equal(digest(rootHtml), digest(html), 'index.html racine différent de l’asset Android');

for (const density of ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi']) {
  assert.ok(existsSync(`app/src/main/res/mipmap-${density}/ic_launcher.png`), `icône ${density} absente`);
  assert.ok(existsSync(`app/src/main/res/mipmap-${density}/ic_launcher_round.png`), `icône ronde ${density} absente`);
}
assert.ok(existsSync('app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml'));
assert.ok(existsSync('app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml'));

const gradle = readFileSync('app/build.gradle', 'utf8');
assert.match(gradle, /versionCode 51007/);
assert.match(gradle, /versionName '5\.10\.7'/);
assert.match(gradle, /applicationId 'mg\.appmada\.rhaystudio\.v5'/);

const activity = readFileSync('app/src/main/java/mg/appmada/rhaystudio/MainActivity.java', 'utf8');
assert.match(activity, /MediaStore\.Files\.getContentUri/);
assert.match(activity, /safeMime\.startsWith\("audio\/"\)/);

console.log('Rhay Studio 5.10.7: vérifications statiques réussies.');
