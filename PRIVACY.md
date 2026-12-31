# Confidentialité

Halo lit des informations sensibles, comme les notifications. Ce document dit précisément ce qu'il en fait, et où le vérifier dans le code.

## En bref

- Les notifications sont traitées en mémoire. Elles ne sont ni enregistrées ni envoyées.
- Aucun compte, aucune publicité, aucune mesure d'audience, aucun serveur Halo.
- Internet sert uniquement à l'actualité (widget, écran verrouillé, veille), aux widgets météo et sport, et à la recherche de villes.

## Ce que Halo lit

| Donnée | Usage | Code |
|---|---|---|
| Notifications, y compris SMS et codes | Affichage dans l'island et sur l'écran verrouillé Halo | `service/NotifService.kt` |
| Lecteur audio en cours | Titre, pochette et commandes | `service/MediaSource.kt` |
| État du téléphone (batterie, réseau, Bluetooth, sonnerie) | Activités de l'island | `service/SystemSource.kt` |
| Liste des apps installées | Écran d'accueil | `home/Apps.kt` |

Le service d'accessibilité dessine l'island et exécute les raccourcis touchés. Il est déclaré avec `canRetrieveWindowContent="false"` : Android ne lui donne pas accès au contenu de l'écran.

Par défaut, le contenu des messages est masqué quand le téléphone est verrouillé.

## Ce que Halo garde sur le téléphone

Les réglages, la disposition de l'accueil, les notes, la photo choisie, l'heure des derniers plantages et un cache de l'actualité, de la météo et du sport. Tout reste dans l'espace privé de l'app et disparaît à la désinstallation.

La sauvegarde dans le cloud est désactivée. Lors d'un transfert direct vers un nouveau téléphone, les réglages et les notes peuvent être copiés (`res/xml/backup.xml`).

Le bouton « Copier » d'un code le place dans le presse-papiers d'Android, à ta demande.

## Ce que Halo envoie

Tout le réseau passe par un seul fichier, `service/Web.kt`, uniquement en HTTPS.

| Destinataire | Ce qui est envoyé | Quand |
|---|---|---|
| Sites d'actualité suivis | Une demande d'articles et de photos | Widget actualité présent, écran verrouillé ou veille « Actualité » choisis, ou site ajouté |
| Open-Meteo | Les villes choisies (nom ou coordonnées), le texte cherché | Widget avec météo, ou recherche de ville |
| TheSportsDB | Les championnats choisis | Widget sport présent |

Comme pour toute connexion, ces services voient l'adresse IP du téléphone. Halo n'utilise pas le GPS : la ville par défaut vient du fuseau horaire.

Toucher un article affiche son résumé dans Halo, sans nouvelle demande d'article. « Lire la suite » et la recherche Google ouvrent une autre app, qui applique ses propres règles.

## Tout retirer

*Paramètres → Accessibilité* et *Paramètres → Accès aux notifications* coupent chaque accès. Sans widget actualité, météo ou sport, sans écran verrouillé ni veille « Actualité », et sans recherche de ville, Halo ne se connecte pas.
