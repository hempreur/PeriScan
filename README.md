# PeriScanG20 – Scan et gestion des produits périssables

Aux couleurs de l'enseigne G20 (rouge #ED1C24, vert #00A651). L'icône et le logo G20 de l'en-tête sont les fichiers fournis par le magasin (PNG transparents, version claire et version sombre). Le titre « PeriScan » utilise Montserrat ExtraBold Italic (licence SIL OFL, voir `licenses/`).

Application Android native (Kotlin, Jetpack Compose, Material 3) qui sert à scanner les étiquettes des produits périssables, à enregistrer leur DLC et à contrôler les dates de péremption par inventaire. Elle fonctionne entièrement hors connexion : il n'y a ni compte, ni serveur, ni abonnement, et les données restent sur le téléphone.

## Télécharger l'APK de test

Chaque commit poussé sur `main` est compilé automatiquement par GitHub Actions.

- **APK debug** : page [Releases → `debug-latest`](../../releases/tag/debug-latest), fichier `PeriScanG20-debug.apk`.
- Sur le téléphone : ouvrez le fichier, puis autorisez l'installation depuis cette source si Android le demande.
- L'APK debug a l'identifiant `com.periscang20.app.debug`. Il peut donc cohabiter avec une future version release.

## Fonctionnement en deux temps

Les étiquettes scannées sont les **étiquettes de prix en rayon** (étiquettes de gondole). La caméra n'en retient que 4 informations : le **nom**, le **prix** (et le prix au kilo ou au litre s'il est imprimé), le **code-barres**, lu par ML Kit Barcode hors connexion ou à défaut le numéro EAN imprimé, et le **code d'identification** s'il est présent (« Réf. », « Code », « Art. »…). Aucune date n'est lue sur ces étiquettes.

1. **Constituer la base produits** : depuis le tableau de bord, touchez « CONSTITUER LA BASE », puis scannez une fois l'étiquette de prix de chaque produit périssable. Chaque fiche contient le nom, le prix, le code-barres, le code et le rayon. Le rayon est repris d'une étiquette à l'autre. Un code-barres déjà présent est signalé : vous pouvez alors ignorer l'étiquette ou mettre la fiche à jour.
2. **Contrôler les DLC** : créez un inventaire, puis scannez l'étiquette de prix devant le produit. Le produit est reconnu exactement par son code-barres (ou son code), à défaut par la ressemblance du texte. Vous indiquez ensuite la DLC lue sur les emballages, avec les boutons des jours de la période, le calendrier ou « Reprendre la dernière DLC ». Le prix relevé met à jour la fiche.
3. **Compléter la base à tout moment** : un produit inconnu peut être ajouté à la base au moment de son contrôle.

La détection automatique déclenche la capture dès que le même code-barres est lu deux fois de suite.

## Fonctionnalités

| Domaine | Ce qui est implémenté |
|---|---|
| Inventaires | Création, renommage, modification de la période, période de 7 jours par défaut (3, 14 ou 30 jours en un geste), statut en cours ou terminé (lecture seule, réouverture explicite), archivage, suppression après confirmation, historique consultable |
| Scan OCR | CameraX avec la caméra arrière uniquement, zone de cadrage, capture manuelle, détection automatique facultative, flash (torche), indicateur de lecture, recommencer un scan, saisie manuelle si la caméra est absente ou refusée |
| Analyse des dates | Formats JJ/MM/AAAA, JJ-MM-AAAA, JJ.MM.AAAA, AAAA-MM-JJ, JJ/MM/AA (seulement si l'année est plausible) et JJ MOIS AAAA. Correction des confusions OCR (O/0, l/1, S/5…). Classement DLC, DDM, fabrication ou conditionnement selon le mot-clé le plus proche. Numéros de lot ignorés. La première date trouvée n'est jamais retenue automatiquement, et l'utilisateur doit choisir en cas d'ambiguïté |
| Validation | Nom, texte OCR (conservé et corrigeable), dates lues, type de date, n° et heure de scan. Choix de la DLC par puces, par le calendrier de période ou par « REPRENDRE LA DERNIÈRE DLC ». Confirmation demandée si la date est passée ou hors période |
| Scan enchaîné | Mode rapide (validation → caméra rouverte), mode classique (validation → retour), compteur de session, bouton d'arrêt, bascule possible à tout moment |
| Données | Room avec journal WAL. Chaque scan est un enregistrement distinct, jamais fusionné. Le n° d'ordre de scan est attribué dans la même transaction que l'insertion et n'est jamais réutilisé. Photos stockées en fichiers JPEG avec seulement leur chemin en base. Index SQL |
| Tri | DLC croissante, puis ordre de scan. La même règle s'applique à l'écran, aux statistiques, au PDF et au CSV |
| Liste | Groupes par DLC avec leur nombre de produits, recherche, filtres par date, par état DLC et par état de traitement. Détail avec photo et texte OCR, modification (reclassement automatique), suppression avec confirmation et annulation |
| États | Rouge : dépassée. Jaune : aujourd'hui. Orange : proche (nombre de jours réglable, 2 par défaut). Vert : éloignée. Recalculés selon la date du téléphone à chaque ouverture |
| PDF | Format A4, logo, résumé, nombre de produits par DLC, tableau trié à lignes alternées et couleurs d'état. En-têtes répétés, aucune ligne coupée entre deux pages, « Page x / N ». Aperçu intégré, partage, e-mail, impression, ouverture, enregistrement |
| Sauvegarde | Fichier ZIP contenant `backup.json` (schéma versionné), `checksum.txt` (SHA-256) et les photos. Vérification complète avant l'import, fusion ou remplacement après confirmation, import dans une seule transaction. Export CSV pour Excel (UTF-8 avec BOM, séparateur `;`) |
| Base produits | Fiches par rayon, recherche, reconnaissance floue tolérante aux erreurs OCR, détection des doublons, rattachement des scans (nombre de contrôles par fiche), export CSV. Suppression d'une fiche sans effet sur les contrôles déjà enregistrés |
| Paramètres | Nom du service, nombre de jours pour une DLC proche, mode rapide, détection automatique, photos, dernière DLC, thème, grands caractères, sauvegardes, version |

## PDA Honeywell (ScanPal EDA51, CT40, CT60…)

PeriScan pilote le scanner intégré par l'**Intent API Honeywell**, sans bibliothèque externe et sans aucun réglage sur le PDA :

- au premier plan, l'application réclame le scanner. Un appui sur la gâchette envoie le code lu directement à PeriScan ;
- en arrière-plan (partage d'un PDF, réglages Android), le scanner est rendu aux autres applications ;
- **contrôle des DLC** : un appui sur la gâchette devant l'étiquette de prix reconnaît le produit par son code-barres et ouvre directement la validation. Il ne reste qu'à choisir la DLC. Un scan depuis le tableau de bord ouvre aussi directement le contrôle du produit ;
- **constitution de la base** : un appui sur la gâchette enregistre le code-barres. Pour un nouveau produit, « PHOTOGRAPHIER L'ÉTIQUETTE » lit le nom et le prix avec la caméra arrière ;
- dans les listes (produits, base produits), un scan lance la recherche du code.

Dans **Paramètres → Lecteur de codes-barres**, trois modes : Automatique (scanner intégré s'il est détecté), Scanner intégré, Caméra uniquement. Les lecteurs en « mode clavier » (lecteur Bluetooth HID, scanner Honeywell non réclamé) sont aussi acceptés : un code tapé très vite et terminé par Entrée est reconnu comme un scan.

## Bases de référence produits (Open Food Facts, GS1, magasin)

Quand un code-barres scanné n'est pas encore dans la base produits, PeriScan propose le nom du produit
à partir des **bases de référence** (Paramètres → Bases de référence produits). Un même code-barres
n'est conservé qu'une fois, selon la priorité : **fichier du magasin > fichier GS1 > autre référentiel >
Open Food Facts (pack) > Open Food Facts (recherche en ligne)**. Les codes UPC-A (12 chiffres) et GTIN-14
sont ramenés à l'EAN-13 pour éviter les doublons.

- **Pack Open Food Facts France – produits frais** : construit chaque mois par GitHub Actions
  (`.github/workflows/reference-data.yml`, `scripts/build_off_pack.py`) à partir de l'export complet
  OFF, filtré sur les produits vendus en France et les catégories périssables, dédoublonné par code-barres.
  Publié dans la release `reference-off` (≈ 4 Mo compressé, ≈ 224 000 produits en décembre 2026) avec un
  `manifest.json` (empreinte SHA-256 vérifiée au téléchargement). Licence **ODbL 1.0**, © contributeurs
  Open Food Facts.
- **Recherche en ligne** (désactivable) : un code introuvable sur le téléphone est demandé à l'API
  Open Food Facts (délai 4 s) puis mis en cache. Sans réseau, l'application fonctionne normalement.
- **Import de fichiers CSV** (porte ouverte pour les données du magasin) : export de caisse, de la
  centrale ou d'Excel (« CSV UTF-8 » ou « CSV séparateur point-virgule »). Séparateur (`;` `,` tabulation
  `|`) et encodage (UTF-8 / Windows-1252) détectés ; colonnes reconnues automatiquement (EAN/GTIN,
  libellé/désignation, marque, contenance, prix, code article, rayon) et modifiables avant l'import.
  - *Données du magasin* : alimentent la base de référence **et** créent ou complètent les fiches de la
    base produits (même code-barres, sinon même code article ; le nom déjà saisi est conservé, le prix
    est mis à jour).
  - *Fichier GS1 / CodeOnline* : GS1 France réserve CodeOnline Food à ses adhérents (accès payant, pas
    d'API publique). Un export obtenu par ce biais s'importe ici et passe avant Open Food Facts.

## Mode launcher (écran d'accueil)

Dans **Paramètres → Mode launcher**, « ACTIVER LE MODE LAUNCHER » fait de PeriScan l'écran d'accueil du téléphone. Android demande de confirmer ce choix.

- PeriScan démarre automatiquement avec le téléphone, après le déverrouillage de l'écran.
- Le bouton Accueil ramène au tableau de bord, et le bouton Retour ne quitte pas l'application.
- Les autres applications ne sont plus proposées.
- Les barres Android (notifications, navigation) sont masquées en mode immersif. Ce réglage peut être désactivé.
- Un **code de sortie** facultatif (4 à 8 chiffres) protège les réglages du mode launcher. Il n'est jamais stocké en clair, seulement son empreinte SHA-256.
- « REVENIR AU LAUNCHER ANDROID » rend l'écran d'accueil d'origine.

Limite Android : sans le statut « propriétaire de l'appareil » (device owner), aucune application ne peut bloquer totalement le volet de notifications. Un glissement depuis le bord de l'écran affiche les barres quelques secondes. Le partage, l'e-mail et l'impression des PDF continuent de fonctionner.

## Ouvrir et compiler le projet

Prérequis : **Android Studio Ladybug (2024.2) ou plus récent**, JDK 17 (fourni avec Android Studio) et le SDK Android 35.

1. Dans Android Studio : **File → Open**, puis choisissez le dossier du projet.
2. Attendez la fin de la synchronisation Gradle (les dépendances sont téléchargées).
3. Branchez un téléphone en mode développeur, puis cliquez sur **Run ▶**.

En ligne de commande :

```bash
./gradlew assembleDebug            # APK : app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest        # tests unitaires + Robolectric
./gradlew connectedDebugAndroidTest  # tests sur appareil/émulateur (PDF réel, OCR ML Kit réel)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Version release signée

1. Créez une clé (à conserver précieusement, en dehors du dépôt) :
   ```bash
   keytool -genkeypair -v -keystore periscang20-release.jks -alias periscang20 -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Créez `keystore.properties` à la racine du projet. Ce fichier est ignoré par git.
   ```properties
   storeFile=periscang20-release.jks
   storePassword=...
   keyAlias=periscang20
   keyPassword=...
   ```
3. Lancez `./gradlew assembleRelease`. L'APK signé est produit dans `app/build/outputs/apk/release/`.

## Architecture

```
app/src/main/java/com/periscang20/app/
├── AppContainer.kt        Injection de dépendances manuelle
├── domain/                Modèles, règle de tri, calcul des états et statistiques
├── data/db/               Room : entités, DAO, transactions, base
├── data/repository/       Inventaires et produits (règles métier, verrouillage)
├── data/settings/         Paramètres (DataStore)
├── data/files/            Stockage des photos
├── ocr/                   ML Kit et analyse des étiquettes (LabelAnalyzer, testable en JVM)
├── camera/                CameraX : liaison, capture, recadrage, analyse en direct
├── pdf/                   Pagination pure, génération PdfDocument, partage, impression
├── backup/                Sauvegarde ZIP/JSON, vérification, import, export CSV
└── ui/                    Compose : thème, composants, navigation et un dossier par écran
```

L'architecture suit le modèle MVVM : les écrans Compose observent des `StateFlow` exposés par les ViewModels, qui appellent les repositories. Le brouillon de scan est sauvegardé dans le `SavedStateHandle`, ce qui protège la saisie lors d'une rotation ou d'une mort du processus. Un produit validé est écrit immédiatement en base : une erreur sur le scan suivant ne peut pas le faire perdre.

## Tests

| N° (cahier des charges) | Test |
|---|---|
| 1, 2, 3, 4, 5, 10, 11, 12, 13, 16 | `RepositoryTest` (Room via Robolectric) |
| 6, 7 | `DomainTest` (exemple exact du §10) et `RepositoryTest` |
| 8, 9 | `LabelAnalyzerTest` (14 cas : formats, mots-clés, ambiguïtés, lots, dates invalides) |
| 14 | `DomainTest` (pagination) et `PdfAndOcrInstrumentedTest` (PDF réel de plus de 4 pages, sur émulateur) |
| Base produits | `CatalogMatcherTest` (reconnaissance, erreurs OCR, doublons) et `CatalogRepositoryTest` (constitution, ajout pendant la gestion, suppression, sauvegarde) |
| 15 | `BackupTest` (aller-retour complet, fusion sans doublon, remplacement, somme de contrôle, validation) |
| OCR réel | `PdfAndOcrInstrumentedTest.realOcr_readsDlcFromRenderedLabel` (ML Kit sur une étiquette dessinée) |

L'intégration continue (`.github/workflows/android.yml`) compile l'APK, lance les tests unitaires puis les tests instrumentés sur un émulateur API 30.

## Limites connues

- L'OCR ML Kit lit l'alphabet latin. Les étiquettes très brillantes, froissées ou imprimées en matriciel peuvent demander d'activer le flash ou de saisir la date manuellement.
- Le cadrage recadre la zone visible au centre de l'image. Une étiquette placée hors du cadre n'est pas lue.
- L'aperçu intégré affiche les 12 premières pages. Le PDF complet reste disponible via « Ouvrir », « Partager » ou « Imprimer ».
