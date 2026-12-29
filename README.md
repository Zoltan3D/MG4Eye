# MG4Eye

<<<<<<< HEAD
Application caméra 360° et dashcam pour la MG4 Electric (écran d'origine, Android 9). Gratuite et ouverte, sans lien avec MG ou SAIC.

**État : version de développement. La 0.2.1 tourne dans une MG4 Luxury ; les nouveautés de la 0.3.3 n'ont été essayées que dans le simulateur.**

- Une seule app pour les vues et la dashcam : plus de passage de relais entre deux apps.
- Vue de dessus, 3D, avant, arrière, côtés et trottoir, dans des cases que l'on réorganise en P.
- Marche arrière : la vue s'ouvre seule, trois boutons, caméra arrière toujours grande.
- Si l'image arrière n'arrive pas, la caméra d'origine de la voiture reprend la main (logique de 360cam).

## Réglages avec l'image en direct

L'image est à gauche, les options à droite : tout changement se voit tout de suite, « Annuler » revient en arrière.

- **Profils** : Simple, Complet, Parking serré.
- **Image** : couleur de la voiture, 3D ronde ou aux côtés droits, transparence, image débruitée et éclaircie la nuit.
- **Trajectoires** : style, largeur, longueur, rails de lavage auto.
- **Repères** : lignes à 50 cm, 1 m et 2 m, place pour le coffre et les portières, boule d'attelage, remorque.
- **Zoom auto** : la vue de dessus se rapproche de l'obstacle, à partir d'une distance réglable de 20 cm à 1,50 m.
- **Trottoir** : gros plan à plat sur la roue avant et la roue arrière, avec la distance quand le bord est net.
- **Ouverture** et **Clignotants** : quand les vues s'ouvrent et se ferment.

## Aide au parking

En D, à l'arrêt à côté de la place, touche **P** sur la barre de gauche. Glisse le cadre sur la place, puis « C'est parti » :
l'écran donne une consigne à la fois. L'app ne conduit jamais.

- **Créneau** : à partir d'environ 5,30 m, en plusieurs allers-retours si la place est courte.
- **Bataille** : en marche arrière.
- **Sortir** : garé en P, le clignotant vers la route ouvre l'aide, du bon côté.
- Le cadre se cale sur les lignes blanches quand il y en a, et suit leur position pendant la manœuvre.
- La position est estimée avec la vitesse et l'angle du volant ; les capteurs de parking ont le dernier mot.

Pas encore essayée dans une vraie voiture.

## Surveillance et vidéos

- **Point flottant** : vert, ça enregistre ; bleu, une autre appli a pris les caméras ; rouge, rien n'enregistre. Il se déplace avec le doigt.
- **Avec MG4 Control** : ses commandes de surveillance démarrent et arrêtent l'enregistrement.
- **Pendant ton absence** : au retour, les chocs d'abord, puis ceux qui sont restés ou ont collé la voiture, et les
  simples passages en dernier. Un toucher sur la photo lance la vidéo au bon moment.
- **Revoir en 3D** : les quatre caméras sont enregistrées entières, on peut tourner autour de la voiture.
- **Dossier** : sauvegarder une séquence écrit aussi `dossier.html` (vitesse, rapport, clignotants, GPS, photos).
- **Téléphone** : désactivé d'origine. Passe par le service public ntfy.sh ; qui connaît le nom du canal peut le lire.
- **Caméra sale** : prévient après une minute de route environ.
- **Voiture transparente** : montre le sol vu un instant plus tôt. Ce qui arrive ensuite sous la voiture n'apparaît pas.
- **Mémoire** : apprend une manœuvre et la redonne en consignes, au même endroit.

Rien de tout ça n'a encore tourné dans une vraie voiture. Filmer la voie publique est encadré par la loi.

## Journal

MG4Eye note ce qui se passe dans `MG4Eye/journal` sur la clé USB (jamais dans la mémoire interne) : rapport, clignotant,
écran affiché, qui a les caméras, erreurs. Le bouton « Enregistrer un journal complet sur la clé » ajoute le journal d'Android.

## Sauvegarde des réglages

Vidéos et réglages vont **sur la clé USB uniquement**. La mémoire interne de l'autoradio s'use et ne se remplace pas : elle
n'est utilisée que si le conducteur l'autorise, après un avertissement. Les réglages sont sauvegardés dès que quelque
chose change ; après une réinstallation, l'app propose de tout reprendre depuis la clé.

## Essayer sans voiture

`tools/simulator/build.sh` produit une page web : une petite ville, une MG4 au clavier et l'écran de l'app en direct. Le code Java de l'app y est traduit automatiquement, ce n'est pas une copie. `tools/mosaic_sim/run.sh` produit des captures fixes (à lancer en premier).

## Compiler

Chaque envoi sur GitHub lance les tests et produit un APK signé pour la voiture (onglet *Actions*, fichier `MG4Eye-apk`).

=======
>>>>>>> main
## Origine et licences

Code sous GPL-3.0, voir `LICENSE`.

- Basée sur [MG4-360-Camera-App](https://github.com/jamakr4/MG4-360-Camera-App) de jamakr4 et ses contributeurs, GPL-3.0. Sa documentation : `README-360cam.md`. Modifiée depuis le 28 décembre 2026 : nouvel écran (`mosaic/`, `birdseye/Mosaic*`), nouveau nom, mises à jour cherchées dans ce dépôt.
- Projection 3D d'origine offerte à ce projet par andneg7 (Rivela 360). Aucun code, écran ni fichier de l'app Rivela 360 n'est utilisé.
- Modèle 3D : « 2025 MG MG4 » de MattDoesBlender, CC BY-NC-SA 4.0, **usage non commercial uniquement**. Voir `app/src/main/assets/mg4/model3d/ATTRIBUTION.md`.

> C'est une aide, pas un remplacement. Regardez toujours autour de vous et dans les rétroviseurs. Utilisation à vos risques.
