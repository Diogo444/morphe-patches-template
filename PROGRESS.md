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
