# Custom category colors

## Point de départ

Branche `feat/custom-youtube-tabs`, arbre initial propre. Lecture du README du modèle, des guides du patcher, des conventions officielles et de la documentation Desktop. Le modèle utilise Patcher 2.9.2 et les bibliothèques Morphe 2.4.1. Les exemples Neo calculator utilisent une extension Java et des patchs Kotlin.

Les sources YouTube officielles distinguent l'accueil (`FEwhat_to_watch`) des autres pages via les hooks de navigation. `PageAmbientColors` identifie la barre sous le panneau supérieur par `filter_bar`. Le patch de masquage traite séparément la recherche, les commentaires et les vidéos associées. La structure interne des catégories reste à vérifier.

Fichiers ajoutés à cette étape : AGENTS.md et PROGRESS.md.

## Validation initiale

- `./gradlew buildAndroid --console=plain` réussi, avec avertissement Gradle sur les fonctions dépréciées.
- `unzip -tq patches/build/libs/patches-1.0.0.mpp` réussi.
- Aucun APK YouTube identifié et aucun appareil listé par ADB. Prochaine étape : développer le patch pour la cible expérimentale 21.35.448, puis valider sur un APK original.
