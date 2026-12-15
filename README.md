# BansuriFlow

Application Android gratuite pour apprendre et jouer de la **bansuri** (flûte traversière indienne),
avec une partition qui défile en couleurs et l'écoute de votre flûte en direct.

## Ce que fait cette première version (MVP)

- **Ma flûte** : tonalité (note du Sa), réglage fin, diapason, nombre de trous (7 par défaut),
  tableau des doigtés modifiable (touchez un trou : ouvert → bouché → demi-trou).
  Bouton **Étalonner** : jouez la note, l'app retient la justesse réelle de votre flûte.
  Export / import de la configuration en texte.
- **Accordeur** : affiche la note jouée, son doigté, et si elle est juste (en cents).
- **Partitions** : créer, modifier, supprimer. Notation texte simple (voir plus bas). 3 exemples fournis.
- **Jeu** : 7 colonnes colorées (Sa … Ni), les notes descendent vers la ligne de jeu ;
  elles s'illuminent quand le micro vous entend juste. Score en %, vitesse ×0.5 à ×1,
  **mode attente** (la partition s'arrête tant que vous n'avez pas joué la bonne note).
- **Réglages** : noms des notes (Sargam, Do Ré Mi, C D E), couleurs, sensibilité du micro,
  tolérance de justesse, espacement des notes.

Tout fonctionne hors ligne, rien n'est envoyé sur internet.

## Notation des partitions

| Écrire | Signifie |
|---|---|
| `S R G m P D N` | Sa Re Ga Ma Pa Dha Ni |
| `r g d n` (minuscules) | Re, Ga, Dha, Ni komal (bémol) |
| `M` | Ma tivra (dièse) |
| `S'` ou `'S` | octave aiguë |
| `.P` ou `P.` | octave grave |
| `S -` | un tiret seul prolonge la note d'un temps |
| `S:0.5`, `S:2` | durée en temps |
| `_` | silence (un temps) |
| `\|` | barre de mesure (juste visuelle) |
| `# ...` | commentaire |

Exemple : `S R G m | P - D N | S' - - -`

## Lancer l'application sur votre téléphone

1. Installez **Android Studio** (gratuit) : https://developer.android.com/studio
2. *File › Open* et choisissez ce dossier `BansuriFlow`. Laissez Android Studio télécharger ce qu'il faut
   (la première fois, cela prend quelques minutes).
3. Sur le téléphone : *Paramètres › À propos › appuyez 7 fois sur « Numéro de build »*, puis activez
   *Options pour les développeurs › Débogage USB*. Branchez le téléphone en USB.
4. Cliquez sur le bouton ▶ (Run) en haut d'Android Studio.

Si Android Studio propose de mettre à jour une version (Gradle, plugin Android…), acceptez.

## Organisation du code

```
app/src/main/java/com/bansuriflow/
  core/    logique pure, testée : notes (Swara), flûte et doigtés (FluteConfig),
           détection de hauteur (Yin), reconnaissance des notes (NoteMatcher),
           partitions et notation (Score), moteur de jeu (PlayEngine)
  audio/   écoute du micro (PitchListener)
  data/    sauvegarde locale (Storage) et réglages (AppSettings)
  ui/      écrans Jetpack Compose
app/src/test/  tests automatiques de la logique
```

Tests : `./gradlew test`
