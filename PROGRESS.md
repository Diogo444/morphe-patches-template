# Custom category colors

## Point de départ

Branche `feat/custom-youtube-tabs`, arbre initial propre. Lecture du README du modèle, des guides du patcher, des conventions officielles et de la documentation Desktop. Le modèle utilise Patcher 2.9.2 et les bibliothèques Morphe 2.4.1. Les exemples Neo calculator utilisent une extension Java et des patchs Kotlin.

Les sources YouTube officielles distinguent l'accueil (`FEwhat_to_watch`) des autres pages via les hooks de navigation. `PageAmbientColors` identifie la barre sous le panneau supérieur par `filter_bar`. Le patch de masquage traite séparément la recherche, les commentaires et les vidéos associées. La structure interne des catégories reste à vérifier.

Fichiers ajoutés à cette étape : AGENTS.md et PROGRESS.md.

## Validation initiale

- `./gradlew buildAndroid --console=plain` réussi, avec avertissement Gradle sur les fonctions dépréciées.
- `unzip -tq patches/build/libs/patches-1.0.0.mpp` réussi.
- Aucun APK YouTube identifié et aucun appareil listé par ADB. Prochaine étape : développer le patch pour la cible expérimentale 21.35.448, puis valider sur un APK original.

## Première implémentation

- `patches/src/main/kotlin/app/template/patches/youtube/layout/categorycolors/` contient `CustomCategoryColorsPatch.kt` et `Fingerprints.kt`. Le patch est désactivé par défaut. Les options `unselectedColor` et `selectedColor` acceptent chacune un `#RRGGBB` opaque ou une valeur vide pour conserver le style d'origine.
- Cible expérimentale 21.35.448, API 29 minimum. Le nom de paquet, les deux empreintes de certificats et la version proviennent de `youtube/shared/Constants.kt` du dépôt officiel. Les points d'injection suivent `youtube/shared/Fingerprints.kt` et `youtube/misc/navigation/{Fingerprints,NavigationBarHookPatch}.kt`. La lecture de l'identifiant de navigation couvre les pages récupérées du cache. La recherche possède son propre hook.
- `extensions/youtube/` contient le module Gradle, son manifeste minimal et trois classes Java (`CustomCategoryColorsPatch`, `CategoryColors`, `CategoryLifecycle`). Le DEX dédié évite les collisions avec les extensions officielles. L'extension cible les libellés natifs cliquables de `filter_bar` avec fond et sélection explicite. Elle clone le fond, conserve le style pour la restauration et choisit du texte noir ou blanc selon la luminance relative.
- Compilation Kotlin puis `./gradlew buildAndroid --console=plain` réussies. Archive contrôlée avec `unzip -tq`, classes du patch et `extensions/youtube.mpe` présents. Le rendu et les correspondances sur APK restent à tester.
- Étape suivante : ajouter les réglages via le mécanisme officiel d'extension des préférences et tester les calculs de couleur.

## Réglages en application

- Ajout de `CategorySettingsPatch.kt` et `CategorySettings.java`. Modification de `CustomCategoryColorsPatch.kt`, `CustomCategoryColorsPatch.java`, `CategoryColors.java`, `CategoryLifecycle.java` et `extensions/youtube/build.gradle.kts`.
- Le bundle déclare quatre préférences dans `morphe_addon_prefs.xml` pour `morphe_feed_screen`. Avec les classes officielles disponibles, le patch utilise `AddOnManager.registerAddOns()` et les préférences `BooleanSettingPreference` et `ColorPickerPreference`. Références locales : `youtube/misc/addon/AddOnSupport.kt`, `shared/misc/settings/SettingsPatch.kt` et `extensions/youtube/.../addon/AddOnManager.java`.
- Chaque couleur est activable séparément. Les options de compilation définissent les valeurs initiales. En leur absence, les interrupteurs sont désactivés et les sélecteurs proposent un bleu et un violet. Au retour dans l'activité, les valeurs sont relues. La bibliothèque partagée est utilisée en `compileOnly`. Le mode autonome utilise les options du patch.
- La recherche de la barre se fait au changement de disposition, avec vérification de la sélection avant le dessin. Une couleur mal formée ou transparente revient au style original.
- `./gradlew buildAndroid --console=plain` et `unzip -tq` réussis, quatre clés présentes dans le DEX. L'intégration des réglages dans YouTube reste à vérifier avec un bundle officiel contenant le contrat add-on.

## Tests automatisés

- Ajout des dépendances de test dans `gradle/libs.versions.toml`, `patches/build.gradle.kts` et `extensions/youtube/build.gradle.kts`. Tests dans `extensions/youtube/src/test/` et `patches/src/test/`, avec quatre fichiers smali synthétiques. Les APK de test sont générés dans un répertoire temporaire JUnit.
- `./gradlew :patches:test :extensions:youtube:testDebugUnitTest --console=plain` réussi, 6 tests, 0 échec. Deux tests Java vérifient la syntaxe et un contraste d'au moins 4,5:1 pour 4 913 couleurs opaques. Quatre tests Kotlin vérifient les options, les appels injectés dans le DEX, les déclarations de préférences et l'absence de hooks sans couleurs ni intégration officielle. Le moteur utilise `validate = true` sur les données synthétiques.
- Une erreur de cache Kotlin (`EOFException`) a été résolue en redémarrant les démons Gradle. La compilation des tests a ensuite nécessité de remplacer `orEmpty()` sur un `Iterable` nullable par `?: emptyList()`.
- `./gradlew buildAndroid --console=plain` et `unzip -tq patches/build/libs/patches-1.0.0.mpp` réussis. Les fixtures simulent les points d'entrée et les classes officielles. Elles ne couvrent ni l'inflation réelle des préférences ni la hiérarchie visuelle de YouTube.

## Vérification de la ressource

`CustomCategoryColorsPatch.kt` résout maintenant `id/filter_bar` avec `resourceId` au patchage et passe l'identifiant à `CustomCategoryColorsPatch.java`. En présence de couleurs ou de réglages, un APK dépourvu de ce repère échoue explicitement. `CustomCategoryColorsTest.kt` couvre ce cas. Compilation Android, intégrité du bundle et 7 tests réussis, dont 5 côté patcher et 2 côté extension.

## Procédure de validation sur YouTube

**État actuel** — 21.35.448 est une cible expérimentale tirée de `morphe-patches` révision `99002f12e`. Aucune version confirmée. L'APK original manque et ADB ne liste aucun appareil. Les essais suivants restent à réaliser.

1. Obtenir l'APK original monofichier de YouTube 21.35.448, paquet `com.google.android.youtube`, hors dépôt. Vérifier la version avec `aapt dump badging` et les certificats avec `apksigner verify --print-certs`. Comparer les empreintes avec `CustomCategoryColorsPatch.kt`.
2. Dans Morphe Desktop, charger le bundle local `patches/build/libs/patches-1.0.0.mpp`. Activer les options développeur, la validation des fingerprints et la vérification avec le SDK Android. En CLI, depuis la racine du modèle, définir `DESKTOP` comme chemin du JAR Desktop et `APK` comme chemin de l'APK original. Utiliser un dossier de sortie extérieur au dépôt.

   ```bash
   java -jar "$DESKTOP" patch -p patches/build/libs/patches-1.0.0.mpp \
     --exclusive -e "Custom category colors" \
     '-OunselectedColor=#F4DB75' '-OselectedColor=#183B6A' \
     --validate --verify-with-sdk "$HOME/Android/Sdk" \
     -o /tmp/youtube-category-test.apk "$APK"
   ```

3. Vérifier les correspondances uniques de l'activité, du fragment de navigation, de la recherche et de l'écriture de l'endpoint. Pour la lecture de l'identifiant, le hook officiel autorise une ou deux méthodes équivalentes. Vérifier l'absence d'erreurs de vérification DEX. Relever les messages et la version de chaque bundle.
4. Refaire le test avec le bundle officiel contenant le contrat add-on, ajouté via un second `-p`. Pour l'installation, choisir les patchs officiels adaptés au mode d'installation et conserver les options de validation. Tester aussi le patch de masquage de la barre, puis la personnalisation du thème. Vérifier les quatre entrées dans les paramètres Morphe du fil d'accueil.
5. Sur un appareil de test Android 10 ou ultérieur, utiliser une installation de test compatible avec la signature et le mode choisis. Ouvrir Accueil et alterner entre Tous, Jeux vidéo, Musique et les autres catégories disponibles. Vérifier la couleur sélectionnée, les autres fonds, le texte noir sur jaune et blanc sur bleu, les formes et les retours tactiles.
6. Modifier chaque couleur depuis les paramètres Morphe et revenir à l'accueil. Désactiver chaque interrupteur séparément puis les deux. Vérifier la restauration, le redémarrage, la rotation, les thèmes clair et sombre, le défilement horizontal, le rafraîchissement et le retour depuis une page en cache.
7. Comparer à l'original avec TalkBack, navigation au clavier, taille de texte agrandie et focus. Vérifier que les catégories restent accessibles et que la recherche, les abonnements, les chaînes, les commentaires et les vidéos associées gardent leur apparence habituelle. Consulter `adb logcat -s CategoryColors AndroidRuntime` en cas d'erreur.
8. Si le style ne change pas, inspecter la hiérarchie de `filter_bar` sur l'appareil. Relever la classe des libellés, le propriétaire du fond et le signal de sélection. L'implémentation actuelle exige au moins deux libellés natifs cliquables avec fond et une sélection unique. Les variantes Litho, Compose ou les catégories dont l'état est porté par un parent nécessitent une analyse distincte. Documenter les résultats avant d'élargir la liste des versions.

## Vérification finale du bundle

Le générateur du modèle a chargé le fichier `.mpp` dans un répertoire temporaire. Il a identifié `Custom category colors`, les deux options, le paquet YouTube et la cible expérimentale 21.35.448. Compilation, intégrité de l'archive et 7 tests réussis. La procédure ci-dessus est documentée dans PROGRESS.md.

## Correction du chargement Android

Le fichier importé sur le téléphone et l'ancien fichier local avaient le même SHA-256 (`f43618a6…`). Le manifeste, l'index `META-INF/morphe/patch-classes`, les classes JVM et les extensions étaient présents. Le DEX principal manquait. Le chargeur `loadPatchesFromDex` du Patcher 2.9.2, exécuté sur le téléphone API 37 arm64 via ADB, a reproduit l'échec `Failed to find entry 'classes.dex'`. La découverte JVM réussissait malgré cette absence.

Le plugin 2.3.1 ajoute le DEX directement au JAR. Le workflow officiel `build_pull_request.yml` signale qu'une tâche JVM ultérieure recrée ce JAR. La comparaison avec le bundle officiel 2.8.0 confirme la présence de `classes.dex` à la racine, en plus des extensions `.mpe`. Les fichiers DEX des extensions servent au patchage de l'application.

- `patches/build.gradle.kts` isole l'archive de travail et copie le résultat Android vérifié par remplacement atomique dans `patches/build/libs/`. Le manifeste indique désormais **Diogo's Patches**, auteur Diogo, Patcher 2.9.2. Les métadonnées fictives du modèle ont été retirées.
- `patches/src/test/kotlin/app/template/patches/AndroidBundleTest.kt` vérifie les déclarations publiques statiques indexées dans le DEX, les références internes, l'extension et la découverte JVM. Les tests précédents exécutaient le patch directement sur des fixtures. Le test DEX statique complète l'essai réel sur ART.
- `./gradlew buildAndroid --console=plain` et les 9 tests réussis. Une exécution ultérieure de `:patches:jar` a retiré le DEX de l'intermédiaire uniquement. Le SHA-256 du livrable a été conservé. Le cache Kotlin DSL du script de compilation a été déplacé temporairement après une erreur `StackOverflowError`, puis reconstruit.
- Le chargeur DEX sur Android a découvert **27 patchs**, dont `Custom category colors` et les deux options. Les autres sont les exemples Neo calculator du modèle. La réimportation dans l'interface Manager reste à vérifier.

## Environnement de test et vérification ART

- Vérification de l'ancien fichier `/sdcard/Download/patches-1.0.0.mpp` (`699 676` octets, `Name: UserXYZ Patches`) : `classes.dex` était effectivement absent. L'APK `morphe-manager-2.13.0.apk` embarque Patcher `2.9.2`, identique à `Patcher-Version: 2.9.2` du nouveau manifeste `Diogo's Patches` (`893 162` octets). Le journal Morphe (`morphe_logcat-2027-01-01-101633.log.txt`) signalait la fin du processus `:patcher` (signal 9) sans pile d'exception ; avec `classes.dex` absent, `PatchLoader.Dex` échoue dès la lecture de l'index `META-INF/morphe/patch-classes`.
- Finalisation de `AndroidDiscovery.kt` et de la tâche Gradle `:patches:prepareAndroidProbe` (détection automatique de `android.jar` depuis `ANDROID_HOME` / `ANDROID_SDK_ROOT` / `~/Android/Sdk`, exécution via `dalvikvm` car `app_process` échoue sur Android 17 faute de `ApplicationSharedMemory`).
- Création de `test.sh` : vérifie les prérequis, compile `./gradlew buildAndroid`, exécute les 9 tests unitaires (`AndroidBundleTest` 2, `CustomCategoryColorsTest` 5, `CategoryColorsTest` 2), valide l'archive et `Diogo's Patches`, vérifie la découverte via `build/tools/morphe-desktop-2.9.0-all.jar list-patches` et via `dalvikvm` sur le Honor Magic 8 Pro (`BKQ-N49`, Android 17 / API 37, arm64-v8a), puis patche un APK YouTube local fourni (`21.35.448` visé) vers `/tmp/morphe-youtube-exp/youtube-category-colors-exp.apk` avec `Clone app` (`app.morphe.android.youtube.exp`), `MicroG support`, `Hide layout components` (pour initialiser `morphe_feed_screen` dans le bundle officiel 2.8.0) et une clé dev stable hors dépôt (`~/.local/share/morphe-dev/dev-youtube.keystore`), avec confirmation interactive obligatoire avant tout `adb install -r` et blocage des paquets protégés (`com.google.android.youtube`, `app.morphe.android.youtube`).
- `./test.sh` exécuté avec succès jusqu'à l'étape 4b (`ART: 27 patches, Custom category colors [unselectedColor, selectedColor]`). En attente de l'APK YouTube `21.35.448` original fourni localement par l'utilisateur et de la réimportation du `.mpp` mis à jour dans Morphe Manager 2.13.0.

## Isolation de paquet et version 1.0.1

- **Cause du conflit d'installation** : en mode autonome (source officielle Morphe désactivée), `Custom category colors` ne modifiait pas le nom de paquet ; l'APK patché conservait `com.google.android.youtube` et échouait à l'installation face au YouTube système (`Package conflict`). De plus, `app.morphe.android.youtube` (`21.40.166`, installé via `com.revanced.net.revancedmanager`) est déjà présent sur le téléphone.
- **Analyse des patchs officiels** : `CloneAppPatch.kt` et `MicroGSupportPatch.kt` dans `morphe-patches` montrent que `Clone app` délègue les permissions et autorités de YouTube à `MicroG support`, et que Morphe MicroG 8.0.2 (`app.morphe.android.gms`, présent sur l'appareil) exige le préfixe `app.morphe.` dès que le paquet est renommé.
- **Solution implémentée** :
  - Extraction des métadonnées partagées dans `patches/src/main/kotlin/app/template/patches/youtube/shared/Constants.kt` (`YOUTUBE_COMPATIBILITY`, `YOUTUBE_PACKAGE_NAME`).
  - Ajout de `Isolate package` (`patches/src/main/kotlin/app/template/patches/youtube/misc/packagename/{IsolatePackagePatch,Fingerprints}.kt`), actif par défaut (`PatchAvailability.REQUIRED` en `STANDARD`/`SHIZUKU`, `UNAVAILABLE` en `MOUNT`), avec l'option `packageName` par défaut `org.diogoandrade.youtube`.
  - En mode autonome (absence de `MicroGSupportPatch` et manifeste encore à `com.google.android.youtube`), `Isolate package` renomme `<manifest package>`, qualifie les noms relatifs de composants (`application`, `activity`, `activity-alias`, `service`, `receiver`, `provider`), renomme les `<permission>`, `<uses-permission>`, `<uses-permission-sdk-23>` et `android:permission` associés, met à jour `<provider android:authorities>` et les `@string/...` référencés dans `res/values/strings.xml`, remplace `SuggestionProvider` / `fileprovider` / `PrimeMethodFingerprint` dans le DEX, et court-circuite `GooglePlayUtilityFingerprint` et `ServiceCheckFingerprint`.
  - En mode combiné avec les patchs officiels Morphe `2.8.0` (`MicroG support` + `Clone app`), `Isolate package` détecte que le paquet a déjà été traité et s'efface sans conflit.
- **Version 1.0.1 et vérifications** : `gradle.properties` passé à `1.0.1`, `test.sh` mis à jour pour détecter dynamiquement `patches-*.mpp` et utiliser `org.diogoandrade.youtube` en `--standalone` ou `app.morphe.org.diogoandrade.youtube` en mode combiné.
- **Tests et déploiement** : `./test.sh` réussi — 12 tests unitaires passés (2 `AndroidBundleTest`, 5 `CustomCategoryColorsTest`, 3 `IsolatePackageTest`, 2 `CategoryColorsTest`), Morphe Desktop découvre 28 patchs (dont `Custom category colors` et `Isolate package`, testé aussi avec `patches-2.8.0.mpp`), `dalvikvm` sur Honor Magic 8 Pro découvre `28 patches`, et `patches/build/libs/patches-1.0.1.mpp` (`912 088` octets) a été poussé dans `/sdcard/Download/patches-1.0.1.mpp`. L'installation réelle sur téléphone reste en attente d'un APK YouTube `21.35.448` local ou de l'application via Morphe Manager 2.13.0.
