# Architecture

Halo tient en un seul module Gradle, sans bibliothèque externe. Trois règles expliquent la plupart des choix :

1. **La logique ne dépend pas d'Android.** Tout `core/` est du Kotlin pur, testé sur l'ordinateur.
2. **Rien ne tourne pour rien.** Pas d'interrogation périodique du système : Halo réagit aux événements et programme une échéance précise.
3. **Un défaut de Halo ne doit pas gêner le téléphone.** Chaque ressource est bornée, et un coupe-circuit arrête l'island en cas de plantages répétés.

## Vue d'ensemble

```mermaid
flowchart LR
    N[NotifService] --> P[Halo.post]
    M[MediaSource] --> P
    S[SystemSource] --> P
    T[TimerCenter] --> P
    P --> E[IslandEngine]
    E -->|IslandState| C[IslandController]
    C --> V[IslandView]
    V -->|gestes| C
    C --> E
```

Les sources traduisent ce qui se passe dans le téléphone en `IslandEvent`. Le moteur décide quoi montrer. Le contrôleur relie le moteur, la vue et les gestes. La vue ne fait que dessiner.

## Paquets

| Paquet | Rôle |
|---|---|
| `core/` | Moteur, ressorts, géométrie, tri des notifications, rangement de l'accueil, lecture des flux, langue de l'app (`Lang.kt`), déroulement du guide de démarrage (`Guide.kt`) |
| `island/` | Dessin de l'island et gestes |
| `service/` | Services Android, sources d'événements, minuteur, réseau, widgets pour les autres écrans d'accueil |
| `home/` | Écran d'accueil, bibliothèque d'apps, icônes, widgets |
| `ui/` | Réglages, écran verrouillé, écran de veille, thèmes et animations de charge, outils de dessin partagés |
| `wallpaper/` | Photo animée |

`Halo.kt` contient l'état partagé (`Halo`) et les réglages (`Prefs`).

## Island

### Décider : `IslandEngine`

Le moteur ne connaît ni horloge ni thread. L'appelant lui passe l'heure, puis le rappelle à `nextDeadline`. Un test peut donc simuler plusieurs minutes en quelques lignes.

Chaque `Kind` porte une priorité et une durée. Une durée nulle signale une activité en cours, comme la musique ; les autres sont des alertes qui expirent.

| Mode | Signification |
|---|---|
| `IDLE` | Au repos |
| `COMPACT` | Une ou deux activités en cours |
| `BANNER` | Une alerte s'impose, comme un appel |
| `EXPANDED` | L'utilisateur a agrandi une activité |
| `HUB` | Panneau rapide |

### Placer : `Geometry`

La taille se calcule à partir du poinçon que déclare l'écran, corrigé pour les Samsung, qui déclarent un rectangle partant du bord. Il n'y a donc aucune table de modèles.

### Animer : `Spring`

Les ressorts sont résolus par formule, pas par pas de temps. Le mouvement est identique à 60, 90 ou 120 Hz, même si une image est perdue. Une fois au repos, un ressort ne demande plus aucune image.

### Afficher : `IslandService`

La fenêtre est de type `TYPE_ACCESSIBILITY_OVERLAY`, le seul qui permette à une app ordinaire de dessiner au-dessus de la barre d'état et de l'écran verrouillé.

One UI déclare la barre d'état absente pour les fenêtres placées au-dessus d'elle. L'island se fie donc à l'orientation, jamais à la visibilité de la barre.

## Écran d'accueil

`HomeLayout` décrit les pages, les dossiers, les widgets et le dock. Il est immuable : chaque modification en produit un nouveau.

- `Categorizer` classe une app par son nom de paquet, puis par la catégorie qu'elle déclare.
- `Organizer` construit une disposition complète pour un modèle.
- `LayoutEditor` déplace et redimensionne. L'élément se pose exactement où on le lâche ; ce qui gêne va à la place libre la plus proche, ou à la page suivante.
- `LayoutCodec` enregistre la disposition en texte et ignore les lignes abîmées.

`HomeView` dessine toute la grille sur un seul `Canvas`. Seuls les widgets d'autres apps sont de vraies vues, hébergées par `AppWidgetHost`.

## Réseau

`service/Web.kt` est le seul fichier qui ouvre une connexion.

- HTTPS obligatoire, y compris après une redirection.
- Taille des réponses plafonnée, délais courts.
- Une seule tâche par sujet, au plus toutes les 30 minutes (2 après un échec).
- Images réduites, dans un cache de 10 Mo.

Les sites WordPress passent par leur API REST, avec le flux RSS en secours. Les médias internationaux ont une adresse de flux déclarée dans `Feeds.sites`. L'analyse est dans `core/Feeds.kt`, donc testée sans réseau.

## Chaleur, batterie et plantages

| État | Effet |
|---|---|
| Écran éteint ou économie d'énergie | Animations permanentes arrêtées |
| Chauffe modérée (niveau 2) | Animations à 5 images par seconde, actualité et fond figés |
| Chauffe forte (niveau 3 et plus) | Animations permanentes arrêtées, boussole coupée |
| Trois plantages en cinq minutes | Mode sûr : ni island, ni widgets tiers, ni écran verrouillé Halo |

L'actualité de l'écran verrouillé et de la veille est dessinée par `ui/NewsBoard.kt`. Les articles sont chargés au plus toutes les 30 minutes, avec ceux des widgets. Entre deux articles, l'image est fixe.

L'écran de veille (`ui/Standby.kt`) suit ses propres règles : 25 images par seconde au plus, 12 si le téléphone tiédit (niveau 1), image fixe sans courant, en économie d'énergie ou dès le niveau 2. Après trois minutes, il ne bouge plus que quinze secondes par minute.

Les niveaux sont ceux de `PowerManager`. Les règles sont dans `core/CrashGuard.kt`.

## Threads

L'état partagé se lit et s'écrit sur le thread principal. Le travail de fond passe par `Halo.io` (un thread) et par le réseau (trois threads, plus quatre pendant le chargement de l'actualité). Tous ont la priorité la plus basse et s'arrêtent quand ils n'ont rien à faire.

## Guide de démarrage

`core/Guide.kt` décide de l'étape suivante et de ce qu'il faut montrer quand l'utilisateur revient des réglages sans l'autorisation. `service/Access.kt` lit l'état réel et ouvre l'écran d'Android le plus proche. `ui/SetupActivity.kt` affiche, et `ui/GuideArt.kt` dessine les démonstrations.

Android n'indique pas à une app qu'elle est bloquée par les « paramètres restreints » : l'opération correspondante est illisible pour elle. Le guide le déduit de la version d'Android, de l'origine de l'installation et du retour sans autorisation. L'accès aux notifications passe avant l'accessibilité, car sa page s'ouvre directement sur Halo et le déblocage vaut pour les deux.

Quand l'autorisation arrive, `IslandService` ou `NotifService` rappelle le guide au premier plan. Rien n'est coché à la place de l'utilisateur.
