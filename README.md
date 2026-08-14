# Rhay Studio Android

Application Android native contenant Rhay Studio 5.10.9.

## Correctifs inclus

- installation propre à partir d'un vrai projet Android ;
- icônes classiques et adaptatives pour tous les lanceurs Android ;
- sélecteur de fichiers natif pour l'import audio et projet ;
- capture microphone native ;
- export vers `Musique/Rhay Studio` via MediaStore ;
- export WAV, MP3 et FLAC ; sauvegarde des projets avec leurs audios dans le stockage privé fiable de l'application ;
- compilation reproductible par GitHub Actions.

## Moteur audio mobile 5.10.9

- mode Éco CPU activé par défaut et mémorisé par appareil ;
- tampon de lecture équilibré pour éviter les craquements ;
- compensation automatique du retard cumulé des compresseurs et groupes ;
- réverbe algorithmique légère sans boucle de feedback et suréchantillonnage réduit pendant l'aperçu Éco ;
- rendu d'export hors ligne inchangé : chaîne complète, convolution et suréchantillonnage HQ à 48 kHz ;
- les pistes muettes, vides ou inaudibles ne construisent pas leur rack lourd.
- aucun élargisseur artificiel n'est placé sur les pistes ni sur le Master : gauche, centre et droite restent exacts, y compris avec une source mono ;
- le panoramique possède une zone centrale verrouillée à zéro ;
- l'Auto-Tune est manuel : l'utilisateur choisit la tonalité, la gamme majeure/mineure et la dose avant d'appliquer ;
- le correcteur traite seulement les zones vocales stables, limite chaque déplacement et rejette automatiquement octave, rupture, pompage ou niveau anormal ;
- les anciennes corrections de hauteur sont automatiquement retirées à l'ouverture d'un projet quand la copie pré-tuner existe ;
- le rack Micro est strictement en série, le monitoring ne contient aucun délai/réverbe et le delay de piste n'a plus de retour de feedback ;
- tous les effets sont désactivés par défaut sur les nouvelles pistes ;
- les racks de piste et de groupe disposent de « Sélectionner tout » / « Désélectionner tout » ;
- les faders d'effets restent réglables par défaut et réactivent leur effet dès qu'ils sont déplacés ;
- la sauvegarde de projet est interne à l'application afin d'éviter définitivement les erreurs MIME Android ;
- le calcul du mastering et l'activation du rack sont deux commandes séparées, avec verrouillage volontaire des faders.

Le mode Éco est recommandé sur smartphone. Pour les projets chargés, centraliser la réverbe et le delay sur un groupe évite de calculer plusieurs copies du même effet.

### Configuration pratique

| Usage | Configuration | Projet conseillé en mode Éco |
| --- | --- | --- |
| Installation / édition simple | Android 7+, 3 Go de RAM, processeur 64 bits | 2 à 3 pistes, effets légers |
| Mixage minimum confortable | Android 9+, 4 Go de RAM, processeur 8 cœurs milieu de gamme | 4 à 6 pistes actives, 1 groupe, ambiance centralisée |
| Recommandé | Android 11+, 6 Go de RAM ou plus | 8 à 12 pistes, 2 groupes, gel des pistes terminées |

La RAM stocke surtout les fichiers audio ; les craquements viennent principalement du processeur audio, de la température, du mode économie de batterie et du nombre de traitements simultanés. Un casque filaire est recommandé pour le monitoring : le Bluetooth ajoute sa propre latence.

## Compilation

```bash
gradle :app:assembleRelease
```

Le résultat est un APK non signé dans `app/build/outputs/apk/release/`. La signature de publication reste volontairement hors du dépôt public.

## Installation et mises à jour

L'identifiant stable de cette nouvelle lignée est `mg.appmada.rhaystudio.v5`. L'ancienne clé de signature n'étant pas disponible, ce nouvel identifiant évite définitivement le refus d'installation causé par un conflit de signature avec l'ancien APK. La nouvelle version peut être installée à côté de l'ancienne, qui pourra ensuite être supprimée après export de ses projets.
