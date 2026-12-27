# GPL Route

Application Android qui trouve où faire le plein de GPL sur un trajet en France, puis lance votre appli de navigation vers la station.

**Bêta.** Les données peuvent être fausses : appelez la station avant un arrêt indispensable.

![Aperçu des écrans](docs/apercu.png)

_Maquette : carte schématique, stations et prix d'exemple._

## Installer

1. Sur le téléphone (Android 8 ou plus récent), ouvrez la page **Releases** et téléchargez le fichier `.apk`.
2. Ouvrez-le et autorisez l'installation depuis cette source.

Si une mise à jour est refusée, désinstallez l'ancienne version : la v0.1 était signée avec une clé temporaire.

## Fonctions

- Suggestions d'adresses pendant la saisie, ou départ de votre position.
- GPL restant estimé de deux façons, au choix : niveau de la jauge, ou km roulés depuis le dernier plein avec votre consommation.
- Plusieurs trajets au choix : le plus rapide, par une autre ville, sans autoroute, ou par la ville que vous indiquez.
- Arrêts conseillés selon l'autonomie et la réserve à garder, avec une station de secours.
- Détour réel de chaque station, en minutes et en kilomètres.
- Fiabilité de chaque station, d'après la date du dernier prix déclaré et OpenStreetMap.
- Guidage étape par étape avec Waze, Google Maps, [Kite](https://github.com/matteofx1/kite-maps) ou Roole Map (si elle accepte la destination), jusqu'à l'arrivée, avec une notification et une solution de rechange si une pompe est en panne.
- Filtre par horaires, à l'heure où vous passerez : départ maintenant, ou à une heure choisie. Ce sont les horaires du guichet, hors jours fériés ; les stations aux horaires incertains sont listées à part.
- Choix de l'arrêt selon le prix, sans ajouter d'arrêt. Mode nuit.

**Jauge GPL :** elle est rarement précise. Elle ne baisse pas régulièrement et peut indiquer vide alors qu'il reste du GPL. Pour un long trajet, préférez le calcul depuis le dernier plein.

## Compiler

Avec Android Studio : **File > Open** sur le dossier, puis **Run**. En ligne de commande, avec un JDK 17 à 21 :

```
./gradlew assembleRelease
```

L'APK se trouve dans `app/build/outputs/apk/release/`.

### Publier une version

1. Ajouter une section `## [x.y] - date` en tête de `CHANGELOG.md` : elle donne le numéro de version et les notes.
2. Envoyer sur `main` : le workflow **Build** compile l'APK.
3. Dans l'onglet Actions, lancer **Publish** (ou envoyer le tag `vx.y`).

## Sources

- Prix, ruptures et horaires : [prix-carburants.gouv.fr](https://www.prix-carburants.gouv.fr), Licence Ouverte.
- Stations : © contributeurs [OpenStreetMap](https://www.openstreetmap.org/copyright), ODbL, via Overpass.
- Adresses et fond de carte : © IGN, Géoplateforme.
- Itinéraires : OSRM, ou OpenRouteService avec une clé facultative.
- Police Barlow, licence OFL (`app/src/main/assets/OFL-Barlow.txt`).

L'application n'est liée à aucun de ces services.
