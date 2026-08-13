# Rhay Studio Android

Application Android native contenant Rhay Studio 5.10.5.

## Correctifs inclus

- installation propre à partir d'un vrai projet Android ;
- icônes classiques et adaptatives pour tous les lanceurs Android ;
- sélecteur de fichiers natif pour l'import audio et projet ;
- capture microphone native ;
- export vers `Musique/Rhay Studio` via MediaStore ;
- export WAV, MP3, FLAC, AAC/M4A et projet `.rhayproj` géré par l'interface Web ;
- compilation reproductible par GitHub Actions.

## Compilation

```bash
gradle :app:assembleRelease
```

Le résultat est un APK non signé dans `app/build/outputs/apk/release/`. La signature de publication reste volontairement hors du dépôt public.

## Installation et mises à jour

L'identifiant stable de cette nouvelle lignée est `mg.appmada.rhaystudio.v5`. L'ancienne clé de signature n'étant pas disponible, ce nouvel identifiant évite définitivement le refus d'installation causé par un conflit de signature avec l'ancien APK. La nouvelle version peut être installée à côté de l'ancienne, qui pourra ensuite être supprimée après export de ses projets.
