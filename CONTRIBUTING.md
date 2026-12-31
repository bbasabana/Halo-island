# Contribuer

Merci de l'intérêt porté à Halo. Les essais sur d'autres téléphones sont aussi utiles que du code.

## Signaler un problème

Ouvre une *issue* avec :

- le modèle du téléphone et la version d'Android ;
- ce que tu as fait, ce que tu attendais et ce qui s'est passé ;
- une capture d'écran si le problème est visible.

> [!WARNING]
> Une capture ou un journal peut montrer tes messages, tes codes ou tes contacts. Masque-les avant de publier.

## Préparer le projet

Il faut un JDK 17 ou plus récent et le SDK Android 36.

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

Cette commande doit réussir avant chaque *pull request*.

## Règles du projet

- **Aucune bibliothèque externe dans l'app.** JUnit reste la seule dépendance, pour les tests.
- **La logique va dans `core/`**, sans import Android et avec un test.
- **Pas d'interrogation périodique.** Utilise un événement du système ou une échéance.
- **Le réseau reste dans `service/Web.kt`.** Toute nouvelle donnée envoyée doit figurer dans [PRIVACY.md](PRIVACY.md).
- **Aucun contenu de notification** dans un fichier, un journal ou une requête.
- **L'interface parle simplement**, en français, sans terme technique.

## Essayer l'island sans attendre un appel

Les réglages proposent 14 exemples à toucher. Ils se lancent aussi par câble :

```bash
adb shell am broadcast -n app.halo.island/app.halo.ui.DemoReceiver --ei n 0 --es do expand
```

`n` va de 0 à 13. `do` accepte `expand`, `hub` ou `close`. Seul `adb` peut appeler ce récepteur.

## Ajouter un texte

L'app parle français et anglais. Chaque texte affiché porte ses deux versions, côte à côte :

```kotlin
tr("Changer la photo", "Change photo")
```

Une liste de textes se déclare avec `get()`, jamais figée dans un `val` : sinon elle garderait l'ancienne langue après un changement. `LangTest` échoue si un texte accentué n'a pas d'anglais ou si une liste est figée. Les clés enregistrées (villes, dossiers) restent en français ; seul leur affichage est traduit.

## Ajouter un site d'actualité

Ajoute une ligne à `Feeds.sites`, dans `core/Feeds.kt` :

```kotlin
Site("exemple.cd", "Exemple")                                       // site WordPress congolais
Site("exemple.com", "Exemple", 3, "https://exemple.com/rss")        // rubrique Monde, avec son flux
Site("example.org", "Example", 3, "https://example.org/rss", true)  // le même en anglais
```

La rubrique vaut 1 pour le Congo, 2 pour l'Afrique et 3 pour le monde. Un site qui bloque les accès automatiques ne doit pas être contourné.

## Ajouter un widget

1. Déclare-le dans `WidgetType` (`core/HomeModel.kt`), avec sa taille en cases.
2. Dessine-le dans `home/MoreWidgets.kt` et relie-le dans `WidgetPainter.kt`.
3. Propose-le dans la liste des widgets de `home/HomeActivity.kt`.
4. S'il utilise Internet, ajoute-le à `WidgetType.online`.

## Publier une version

Réservé au mainteneur, qui détient la clé de signature.

1. Augmente `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Place `keystore.properties` à la racine (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Git l'ignore.
3. Lance les tests et la compilation, puis essaie l'APK sur un vrai téléphone.
4. Publie-le sous le nom exact `Halo.apk` : le lien de téléchargement du README en dépend.

La clé et son mot de passe ne vont jamais dans le dépôt. S'ils sont perdus, plus aucune mise à jour ne pourra s'installer par-dessus Halo.

## Proposer une modification

Un sujet par *pull request*, avec une description de l'effet pour l'utilisateur et le téléphone utilisé pour l'essai. Pour un changement visuel, joins une image avant et après.

En contribuant, tu acceptes que ton code soit publié sous [licence Apache 2.0](LICENSE).
