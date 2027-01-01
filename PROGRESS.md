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
