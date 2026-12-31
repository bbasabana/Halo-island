# Halo

**Une island dynamique et un écran d'accueil pour Android, sans aucune bibliothèque externe.**

[English version](README.en.md) · [Architecture](docs/ARCHITECTURE.md) · [Confidentialité](PRIVACY.md) · [Contribuer](CONTRIBUTING.md)

### [⬇ Télécharger Halo pour Android](https://github.com/bbasabana/Halo-island/releases/latest/download/Halo.apk)

Android 10 ou plus récent · environ 0,5 Mo · [toutes les versions](https://github.com/bbasabana/Halo-island/releases)

Halo entoure la caméra avant d'une island animée qui réagit aux appels, aux messages, à la musique ou à la charge. Il propose aussi un écran d'accueil qui se range tout seul, 22 widgets, un habillage de l'écran verrouillé, un écran de veille animé et une photo animée en fond d'écran.

![L'island au repos, en bannière et avec deux activités](docs/images/island.png)

<sub>Les images de cette page sont des rendus de démonstration : noms, messages et titres sont fictifs.</sub>

## Fonctions

### Island

- **Activités prises en charge :** appels, messages avec réponse directe, codes reçus par SMS (bouton « Copier »), musique, navigation, minuteur, chronomètre, enregistrement, transferts de fichiers, charge, batterie faible, écouteurs, réseau, sonnerie, lampe, verrouillage et déverrouillage.
- **Deux activités à la fois :** la plus importante au centre, l'autre dans une bulle.
- **Notifications en attente :** l'icône de l'app et un compteur restent visibles jusqu'à ce que tu les marques comme vues.
- **Panneau rapide :** lampe, sonnerie, concentration, capture, minuteur et verrouillage.

| Geste | Effet |
|---|---|
| Toucher | Au repos, ouvre le panneau rapide. Sur une activité en cours, l'agrandit. Sur une alerte, ouvre l'app |
| Appui long | Au repos ou sur une activité, ouvre le panneau rapide. Sur une alerte, l'agrandit |
| Glisser vers le bas | Agrandit l'activité, ou ouvre le volet de notifications au repos |
| Glisser vers le haut | Réduit l'island |
| Glisser sur le côté | Masque l'activité. Au repos, marque les notifications comme vues |

<img src="docs/images/island-panel.png" alt="Panneau rapide" width="400">

![Activités agrandies](docs/images/island-expanded.png)

### Batterie et réseau à ton image

Dans *Halo → Island → Batterie et réseau*, choisis ton univers : Classique, Informatique, Sport, Culture ou Mon pays. Les icônes apparaissent dans l'island au repos ; la batterie se vide et passe au rouge à partir de 20 %.

![Les cinq thèmes de batterie et de réseau](docs/images/battery-themes.png)

**Mon pays** prend le pays du fuseau horaire du téléphone, sans localisation. Touche son nom pour en choisir un autre : les 54 pays d'Afrique sont proposés en premier, puis le reste du monde, et la recherche couvre tous les pays. Le drapeau entoure la batterie et ses couleurs passent aux barres du réseau.

![Le thème Mon pays avec trente-six drapeaux](docs/images/battery-countries.png)

### Animation de charge

Liquide, Énergie ou Orbite, avec le pourcentage et l'heure de fin. La couleur suit le thème choisi. Le réglage est dans *Halo → Island → Quand tu branches le chargeur*.

![Les trois animations de charge](docs/images/charging.png)

### Écran d'accueil

- **9 modèles** qui rangent les apps par thème, avec un retour possible au rangement précédent.
- **22 widgets :** horloges, heures du monde, météo, actualité, sport, musique, batterie, notes, boutons rapides, boussole…
- **Actualité :** grande photo, magazine ou liste. Toucher un article ouvre une fenêtre de lecture avec le résumé fourni par le site ; on passe d'un article à l'autre en glissant, et « Lire la suite » ouvre le site. Le widget se fait aussi glisser au doigt, et son bouton liste montre tous les articles reçus, avec un filtre par média.
- **Météo :** jusqu'à 4 villes par widget, même en miniature.
- **Sport :** 14 compétitions, jusqu'à 4 par widget, qui défilent.
- **Widgets des autres apps**, déplaçables et redimensionnables. Les voisins s'écartent pendant le déplacement.
- **Apparence :** 10 styles d'icônes, 5 docks, 3 matières de widgets et 14 couleurs d'accent.

![Modèles d'écran d'accueil](docs/images/home.png)
![Widgets](docs/images/widgets.png)
![Actualité, météo et sport](docs/images/live-widgets.png)

### Écran verrouillé et fond d'écran

Deux styles : **Horloge** (six horloges, les notifications empilées et ta photo animée au réveil de l'écran) et **Actualité** (une carte par article, à faire glisser sans déverrouiller). Le style Actualité montre DecryptEco au départ ; jusqu'à cinq médias se choisissent dans *Halo → Écran*. Quand Halo est l'accueil par défaut, son écran verrouillé est actif, et tu peux le changer ou le couper à tout moment. Cet habillage se place **devant** le verrouillage d'Android : l'empreinte, le visage ou le code restent obligatoires.

![Horloges de l'écran verrouillé](docs/images/lock.png)

![Actualité sur l'écran verrouillé et en veille](docs/images/news-lock.png)

### Écran de veille

Trois animations sur fond noir (Soie, Galaxie, Sphère) et un style **Actualité** qui fait défiler les articles, avec l'heure, la météo, la batterie, le prochain réveil et le **nombre** de notifications, jamais leur contenu.

Il utilise l'écran de veille d'Android, qui se lance pendant la charge : *Halo → Écran → Activer*. Le mouvement est continu pendant trois minutes, puis dure quinze secondes par minute. Il s'arrête sans courant, en économie d'énergie ou si le téléphone chauffe. L'affichage se décale de quelques pixels chaque minute pour ne pas marquer l'écran.

![Écran de veille](docs/images/standby.png)

## Compatibilité

| | |
|---|---|
| Android | 10 (API 29) ou plus récent |
| Testé sur | Galaxy S24 Ultra, Android 16 |
| Prévu pour | Galaxy S20 et suivants, Tecno, et tout appareil à caméra centrée |
| Langues | Français et anglais : celle du téléphone par défaut, au choix dans *Halo → Island → Langue* |

L'island calcule sa taille à partir du poinçon déclaré par l'écran : il n'y a pas de liste de modèles à tenir à jour. Un essai sur un autre téléphone est la contribution la plus utile du moment.

## Installer

1. Sur le téléphone, télécharge [Halo.apk](https://github.com/bbasabana/Halo-island/releases/latest/download/Halo.apk) et ouvre le fichier.
2. Accepte « Installer des applis inconnues » pour ton navigateur.
3. Sur Samsung, si l'installation est bloquée : *Paramètres → Sécurité et confidentialité → Blocage auto*. Désactive-le le temps de l'installation, puis réactive-le.

Pour mettre Halo à jour, installe la nouvelle version par-dessus l'ancienne : tes réglages restent en place. Télécharge Halo uniquement depuis ce dépôt.

<details>
<summary>Vérifier que l'APK est authentique</summary>

L'empreinte SHA-256 du fichier figure dans les notes de chaque version. Le certificat de signature, lui, ne change pas :

```bash
apksigner verify --print-certs Halo.apk
```

```text
CN=BBasabana, O=Halo
SHA-256 : 11c575c85e62e165f174c7f30feb89fc734c065a9cc7f4f23f12a270de1bfb12
```

</details>

### Premier démarrage

Ouvre **Halo** : un guide s'affiche et avance une question à la fois. Tout peut être passé, et refait plus tard dans *Halo → Island → Refaire le guide de démarrage*.

1. **Accueil :** Halo devient l'écran d'accueil par défaut, si tu le veux.
2. **Autorisations :** le guide ouvre le bon écran pour chacune, montre quoi toucher, et revient tout seul dès qu'elle est donnée.
3. **Goûts :** pays et thème de la batterie, modèle d'accueil, icônes, médias, écran verrouillé, photo animée, écran de veille.

![Guide de démarrage](docs/images/setup.png)

<details>
<summary>« Paramètre restreint », interrupteur grisé, ou Halo introuvable dans l'accessibilité</summary>

Depuis Android 13, une application installée depuis un fichier est bloquée tant que tu ne l'as pas permise. Le guide détecte la situation et montre ces étapes :

1. Touche une première fois l'interrupteur grisé de Halo et ferme le message. Sans ce refus, le menu ⋮ de l'étape suivante n'apparaît pas.
2. Ouvre *Paramètres → Applications → Halo → ⋮ → Autoriser les paramètres restreints*, puis confirme avec ton code.
3. Reviens activer Halo.

Dans l'accessibilité, Halo se trouve sous **Applications installées** sur Samsung, et sous **Applications téléchargées** sur la plupart des autres marques.

</details>

## Autorisations

| Autorisation | Pourquoi |
|---|---|
| Service d'accessibilité | Dessiner au-dessus de la barre d'état et de l'écran verrouillé ; capture et verrouillage à ta demande. Le service ne lit pas l'écran (`canRetrieveWindowContent="false"`). |
| Accès aux notifications | Afficher les appels, les messages et le lecteur en cours |
| Téléphone | Répondre et refuser depuis l'island |
| Bluetooth | Afficher la batterie des écouteurs |
| Ne pas déranger | Changer la sonnerie et le mode concentration |
| Batterie sans restriction | Garder l'island ouverte. Demandée seulement sur les marques qui ferment les apps en arrière-plan (Tecno, Infinix, Xiaomi, Oppo, Vivo, Huawei…). |
| Internet | Actualité (widget, écran verrouillé, veille), météo, sport et recherche de villes |

Halo n'a ni compte, ni publicité, ni mesure d'audience. Le détail de ce qui est lu, gardé et envoyé est dans [PRIVACY.md](PRIVACY.md).

## Consommation

Mesures faites le 29 décembre 2026 sur un Galaxy S24 Ultra, accueil affiché et actualité en défilement (version 1.0) :

| | |
|---|---|
| Processeur | 3,6 % d'un cœur |
| Mémoire (PSS) | 164 Mo |
| Taille de l'APK | environ 0,5 Mo |

L'écran de veille (version 1.1, style Soie) utilise environ 30 % d'un cœur pendant que l'animation bouge, téléphone branché. Entre deux mouvements, rien n'est redessiné avant la minute suivante.

Les animations permanentes ralentissent puis s'arrêtent quand le téléphone chauffe ou passe en économie d'énergie. Après trois plantages en cinq minutes, Halo démarre en mode sûr, sans island ni widgets tiers.

## Développer

Il faut un **JDK 17 ou plus récent** et le **SDK Android 36**.

```bash
git clone https://github.com/bbasabana/Halo-island.git
cd Halo-island
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Gradle trouve le SDK par `ANDROID_HOME`, ou par la ligne `sdk.dir=…` du fichier `local.properties`. Sur macOS, `./dev.sh` remplace `./gradlew` et utilise le Java fourni avec Android Studio.

Sans fichier `keystore.properties`, la version `release` est signée avec la clé de debug de ta machine. Android refuse de l'installer par-dessus la version officielle : désinstalle d'abord celle-ci, ce qui efface ses réglages.

```bash
./gradlew testDebugUnitTest   # 85 tests, sans téléphone ni émulateur
./gradlew lintDebug
```

Le code est en Kotlin et dessine directement sur `Canvas`. La logique vit dans `core/`, sans dépendance à Android, ce qui permet de la tester sur l'ordinateur. Commence par [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), puis [CONTRIBUTING.md](CONTRIBUTING.md).

## Limites connues

- L'écran verrouillé d'Android ne peut pas être remplacé, seulement précédé.
- Les icônes de la barre d'état et l'Always On Display appartiennent au système : Halo ne peut pas les modifier.
- One UI peut encore afficher ses propres bulles de notification ; Halo propose un raccourci vers le réglage qui les réduit.
- En paysage, l'island s'efface, sauf pour un appel ou une alarme.
- Certains sites d'actualité refusent les accès automatiques. Halo ne contourne pas ces protections.
- Restent à valider sur un vrai appareil : appels et transferts Bluetooth réels, téléphones Tecno, usage prolongé sur batterie.

## Services tiers

| Service | Usage | À savoir |
|---|---|---|
| [Open-Meteo](https://open-meteo.com/) | Météo et recherche de villes | Offre gratuite réservée à un usage non commercial, données CC BY 4.0 |
| [TheSportsDB](https://www.thesportsdb.com/) | Matchs et classements | Clé d'essai publique, limitée |
| Sites d'actualité | Titres, photos et liens vers l'article | Les contenus appartiennent à leurs éditeurs |

Si tu distribues une version de Halo, vérifie les conditions de chaque service.

## Licence

[Apache 2.0](LICENSE). Les icônes viennent de Material Icons, voir [NOTICE](NOTICE).

Halo est un projet indépendant, sans lien avec Apple, Samsung, Tecno ou Google. Les marques citées appartiennent à leurs propriétaires.
