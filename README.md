# MG4Eye

Application caméra 360° et dashcam pour la MG4 Electric (écran d'origine, Android 9). Gratuite et ouverte, sans lien avec MG ou SAIC.

**État : version de développement. Jamais encore installée dans une voiture.**

- Une seule app pour les vues et la dashcam : plus de passage de relais entre deux apps.
- Vue de dessus, 3D, avant, arrière, côtés et chaque roue, dans des cases que l'on réorganise en P.
- Marche arrière : la vue s'ouvre seule, trois boutons, caméra arrière toujours grande.
- Si l'image arrière n'arrive pas, la caméra d'origine de la voiture reprend la main (logique de 360cam).

## Aide au créneau et à la bataille

En D, à l'arrêt à côté de la place, touche **P** sur la barre de gauche. Glisse le cadre sur la place, puis « C'est parti » :
l'écran donne une consigne à la fois (avancer, s'arrêter, braquer, reculer). L'app ne conduit jamais. La position est
estimée avec la vitesse et l'angle du volant : elle dérive un peu, les capteurs et la caméra restent la référence.
Pas encore essayée dans une vraie voiture.

## Essayer sans voiture

`tools/simulator/build.sh` produit une page web : une petite ville, une MG4 au clavier et l'écran de l'app en direct. Le code Java de l'app y est traduit automatiquement, ce n'est pas une copie. `tools/mosaic_sim/run.sh` produit des captures fixes (à lancer en premier).

## Compiler

Chaque envoi sur GitHub lance les tests et produit un APK signé pour la voiture (onglet *Actions*, fichier `MG4Eye-apk`).

## Origine et licences

- Basée sur [MG4-360-Camera-App](https://github.com/jamakr4/MG4-360-Camera-App) de jamakr4 et ses contributeurs, GPL-3.0. Sa documentation : `README-360cam.md`. Modifiée depuis le 28 décembre 2026 : nouvel écran (`mosaic/`, `birdseye/Mosaic*`), nouveau nom, mise à jour automatique désactivée.
- Projection 3D d'origine offerte à ce projet par andneg7 (Rivela 360). Aucun code, écran ni fichier de l'app Rivela 360 n'est utilisé.
- Modèle 3D : « 2025 MG MG4 » de MattDoesBlender, CC BY-NC-SA 4.0, **usage non commercial uniquement**. Voir `app/src/main/assets/mg4/model3d/ATTRIBUTION.md`.

> C'est une aide, pas un remplacement. Regardez toujours autour de vous et dans les rétroviseurs. Utilisation à vos risques.
