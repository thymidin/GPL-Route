# Changelog

Les notes de chaque version publiée sur GitHub viennent de ce fichier.

## [0.3.2] - 2026-12-27

### Ajouté
- Choix de l'appli de navigation juste au-dessus de « Démarrer », et pendant le trajet : Waze, Google Maps, Kite et Roole Map. Seules celles qui sont installées et acceptent une destination s'affichent.
- Le prix compte dans le choix de l'arrêt : une station moins chère un peu plus tôt est préférée si elle n'ajoute pas d'arrêt.

### Corrigé
- Waze s'ouvre dans l'appli, et non plus sur son site.
- Quand aucune station n'est à portée, l'appli prévoit de rouler à l'essence jusqu'à la suivante au lieu d'abandonner tous les pleins.
- « Faire le plein ici plutôt » ne saute plus un plein indispensable situé avant la station choisie.
- Un trajet en cours n'est plus effacé sans confirmation, et on peut le reprendre depuis les résultats.
- Le filtre d'horaires regarde l'heure de passage, et non celle du départ. Les stations dont l'ouverture n'est pas sûre sont listées à part.
- Un prix de plus de 90 jours n'est plus jugé « assez fiable ». Au-delà de 30 jours, son âge est affiché et il ne peut plus être « le moins cher ».
- « Dernier plein » sans kilométrage saisi n'est plus compté comme un réservoir plein.
- « Ma position » n'utilise plus une position vieille de plusieurs minutes.

### Retiré
- Le bouton « Trajet complet dans Google Maps » et le choix de l'appli dans les Réglages.

## [0.3.1] - 2026-12-27

### Modifié
- Un seul bouton « Démarrer avec Waze » en haut du résultat, au lieu d'un bouton par étape.
- Waze s'ouvre sur l'aperçu de la destination : on y choisit sa route avant de partir.
- La ville de passage est un simple repère. Waze n'y conduit plus.
- Par défaut, seules les stations ouvertes en ce moment sont proposées.
- « Faire le plein ici plutôt » remplace l'arrêt conseillé par la station choisie.

### Ajouté
- L'appli explique pourquoi un arrêt est conseillé tôt, par exemple quand les stations suivantes sont fermées.

## [0.3] - 2026-12-27

### Ajouté
- Mode « En route » : l'appli enchaîne les étapes avec Waze, de station en station jusqu'à l'arrivée.
- Notification du trajet en cours, avec un bouton pour passer à l'étape suivante.
- Le trajet en cours est enregistré : on le retrouve même si Android ferme l'appli.
- « Pas de GPL ici » : propose les stations encore à votre portée quand une pompe est en panne.
- Horaires : toutes les stations, celles ouvertes maintenant, ou celles ouvertes à une heure choisie. L'état à votre heure de passage est indiqué pour chaque station.

### Corrigé
- Après le dernier plein, on peut maintenant se faire guider jusqu'à l'arrivée.
- Une station avec automate 24h/24 n'est plus annoncée ouverte jour et nuit : rien ne garantit que l'automate serve du GPL.

## [0.2.1] - 2026-12-27

### Corrigé
- Le détour est maintenant calculé par la route. Une erreur dans la requête faisait afficher une estimation à vol d'oiseau pour toutes les stations.
- Les stations sans prix GPL déclaré à l'État ne sont plus affichées : beaucoup n'en vendent pas. Un réglage permet de les montrer.

### Modifié
- Le détour est donné en minutes et en kilomètres. S'il n'a pas pu être calculé, l'appli l'indique au lieu de l'estimer.

## [0.2] - 2026-12-27

### Ajouté
- Plusieurs trajets au choix : le plus rapide, par une autre grande ville, ou sans autoroute. On les touche dans la liste ou sur la carte.
- « Passer par une ville », pour suivre le trajet de votre choix.
- Écran Réglages : voiture, Waze ou Google Maps, autoroutes, mode jour ou nuit.
- Écran À propos : version, sources, vie privée, signalement d'un problème.

### Modifié
- Les réglages de la voiture sont passés dans l'écran Réglages.

## [0.1] - 2026-12-27

Première bêta publique.

### Ajouté
- Stations GPL sur un trajet en France, d'après les prix déclarés à l'État, vérifiées avec OpenStreetMap.
- Arrêts conseillés selon l'autonomie et la réserve à garder, avec une station de secours.
- Détour réel de chaque station, en minutes et en kilomètres.
- GPL restant estimé au choix : niveau de la jauge, ou km roulés depuis le dernier plein avec la consommation.
- Ouverture dans Waze, ou dans Google Maps avec 3 arrêts au plus.
- Mode nuit.
