# Style commun des applications Sindry pour Android

Demande de l'utilisateur (25/12/2026) : « Toutes les applis Sindry doivent avoir un style unifié.
Le style du Launcher est bien ». **Sindry Launcher est donc la référence.** Ce guide décrit ce que
fait son code ; en cas de doute, le code gagne.

Fichiers à reprendre, dans `app/src/main/java/io/github/burnout293/launcher/` :

| Fichier | Contenu |
|---|---|
| `ui/Look.kt` | couleurs des trois apparences, textes |
| `ui/Common.kt` | boutons, puces, interrupteurs, lignes, champ de saisie ; rubriques, choix en aperçu, choix expliqués, faits, fond des aperçus |
| `ui/Root.kt` | feuille qui monte du bas, message bref |
| `ui/SettingsPage.kt` | réglages : liste des rubriques, pages, recherche |
| `ui/Topics.kt` | rubriques, parties et recherche dans les réglages |
| `MainActivity.kt` | flou du fond d'écran (`watchBlur`, `blur`) |
| `res/values/themes.xml` | fenêtre transparente au-dessus du fond d'écran |
| `res/font/archivo.ttf`, `res/drawable/g_*.xml` | police et icônes |

On copie ces fichiers et on change le paquet. On ne réinvente pas un composant qui existe déjà.

## L'idée

Le fond d'écran du téléphone, flouté et assombri, sert de fond. Tout est posé dessus en blanc, sur
des surfaces à peine visibles. La couleur vient du fond d'écran, pas de l'application.

- Interface toujours sombre, même si le téléphone est en thème clair.
- Pas de couleur décorative, pas de dégradé, pas d'ombre sous les surfaces.
- Un seul élément plein par groupe : le choix actif ou l'action principale.

## Apparence

Réglages > Apparence propose les trois mêmes choix, avec les mêmes noms : **Verre flouté** (par
défaut), **Encre**, **Couleurs du fond**.

| Rôle | Verre flouté | Encre |
|---|---|---|
| Voile sur le fond d'écran | `#080B14` à 46 % (80 % si le téléphone ne floute pas) | page opaque `#18222D` |
| Surface, champ, bouton (`card`) | blanc à 13 % | `#24313E` |
| Feuille, page de réglages (`sheet`) | `#1A202D` | `#18222D` |
| Choix actif (`accent`) et son texte | blanc, `#131A24` | `#FFC42E`, `#16202B` |
| Texte secondaire (`dim`) | blanc à 74 % | `#A5B2BE` |
| Filet (`rule`) | blanc à 16 % | `#33424F` |

« Couleurs du fond » calcule ces teintes à partir du fond d'écran : voir `Look.of`.

- Flou : 26 dp au plus, Android 12 et suivants. Android le coupe pour économiser la batterie :
  suivre `addCrossWindowBlurEnabledListener` et passer au voile épais.
- **Longues listes et lecture : voile à 68 %** en Verre flouté. À 46 %, le texte secondaire devient
  difficile à lire sur un fond d'écran clair.
- **Verre au-dessus d'une image ou d'une vidéo de l'application** : Android ne floute que ce qui est
  derrière la fenêtre. Dessiner une petite copie floutée de l'image, puis le voile `#080B14` à 68 %.
  Modèle : `ui/Backdrop.kt` de Sindry Wallpapers.
- Destruction : `#C93A36`, seulement pour une corbeille ou une suppression.
- Message bref : fond `#F4F6F8`, texte `#16202B`.

## Texte

Police **Archivo** (variable), dont la largeur change selon le rôle. Tailles en sp.

| Rôle | Taille, graisse, largeur |
|---|---|
| Titre de page | 26, 640, 113 |
| Titre de feuille | 20, 640, 113 |
| Texte fort | 16, 600, 100 |
| Texte courant | 16, 400, 100 |
| Bouton | 15, 600, 100 |
| Détail | 14, 400, 100 |
| Légende | 12, 500, 100 |

Titres avec une majuscule au début seulement.

## Formes et mesures

- Arrondis : bouton 9 dp, liste de valeurs 8, image 10, carte 12, petite tuile 13, puce 22,
  haut de feuille 20. Champ de saisie et interrupteur entièrement ronds.
- Curseur : rail de 4 dp couleur `rule`, partie active blanche dans les trois apparences, bouton
  rond de 22 dp couleur `accent`. Modèle : `ui/Controls.kt` de Sindry Wallpapers.
- Marges : 18 dp sur les côtés, 8 dp entre les boutons et les puces.
- Cible tactile : 44 dp au moins.
- Listes : filets fins entre les lignes, pas une carte par ligne.
- Le contenu passe sous les barres d'Android, avec ses marges.

## Icônes

- Dans l'application : [Lucide](https://lucide.dev), trait de 1,5, 22 dp, blanches, fichiers `g_nom.xml`.
- Sur l'accueil : le même fond de vagues sombres (`ic_launcher_background.xml`), un symbole blanc
  et une seule touche de jaune `#FFC42E`. Toujours une version monochrome.

## Tuiles des Réglages rapides

Choix de l'utilisateur (26/12/2026) : Launcher aucune ; Explorer « Accès PC » et « Envoi QR » ; News
« Télécharger les actus » ; Wallpapers quatre au plus, réglables. Ne pas en ajouter sans sa demande.
Modèle de code : `tiles/` du Launcher 0.2.0, dans l'historique (commit `3e60dd3`).

- Une bonne tuile agit d'un geste ou mène droit à une chose précise ; elle ne fait jamais qu'ouvrir
  l'application.
- État toujours vrai, même quand il a changé ailleurs. S'il manque une condition, l'appui mène à
  l'écran qui la règle : jamais de tuile muette.
- Nom de 13 caractères au plus, clair sans connaître l'application. Sous-titre (Android 10 et plus)
  parfois coupé après 6 lettres : l'essentiel d'abord, rien d'indispensable ; la page « Tuiles
  rapides » explique chacune. Icône Lucide en vecteur blanc, 24 dp, fond transparent, sans couleur
  imposée.
- Un `TileService` par tuile, exporté, protégé par `BIND_QUICK_SETTINGS_TILE` ; `TOGGLEABLE_TILE`
  pour les interrupteurs. Aucune autorisation de plus. Le nom de la classe ne change plus après la sortie.
- État qui ne dépend que de l'application : `ACTIVE_TILE`, et `requestListeningState` quand il change,
  pas à chaque retour dans l'application. État qui dépend d'Android (réseau, autorisation,
  verrouillage) : sans `ACTIVE_TILE`, Android relit la tuile à chaque ouverture du volet.
- Une tuile se dessine dès `onTileAdded`, sans attendre qu'Android l'écoute.
- Application fermée, Android 14 refuse de lancer un service de premier plan depuis une tuile
  (`ForegroundServiceStartNotAllowedException`) : se replier sur un écran de l'application.
- Ouvrir un écran : `startActivityAndCollapse(PendingIntent)` immuable dès Android 14, la forme
  `Intent` avant. L'activité traite `onCreate` et `onNewIntent`.
- Appui long (`QS_TILE_PREFERENCES`) : l'écran lié à cette tuile.
- Écran verrouillé : ce qui montre du contenu personnel passe par `unlockAndRun`, et le sous-titre
  n'en dit rien. Attendre ensuite que `isLocked` soit faux (3 secondes au plus) avant d'ouvrir l'écran,
  sur toutes les versions d'Android : sinon le volet reste ouvert ou l'appui se perd.
- Réglages, section « Tuiles rapides » : une ligne par tuile, bouton « Ajouter » (Android 13 et plus)
  ou « Ajoutée ». Sinon, la marche à suivre en deux phrases.

## Page Réglages

Le modèle commun est dans Sindry Core, `docs/REGLAGES.md`. Briques à reprendre de `ui/Common.kt` :

- `TopicLine` : une rubrique, avec l'état actuel en dessous. `SearchButton` : le champ qui ouvre la recherche.
- `PreviewChoices` : choix côte à côte avec un aperçu dessiné, et la phrase du choix fait. Deux colonnes en
  très grand texte. `waves` remplace le fond d'écran, avec sa teinte quand Android la donne.
- `ExplainedChoices` : choix l'un sous l'autre, chacun avec sa phrase. `Facts` : ce qui est compris, puis non.

`Topics.kt` tient la liste des pages et de leurs parties. Les pages se construisent à partir d'elle et la
recherche la lit : un nouveau réglage s'ajoute donc dans `Part`, avec ses mots, puis dans `PartContent`.

## Mouvement et gestes

- Court et discret : 120 à 220 ms, fondu ou glissement. Rien ne bouge sans raison.
- Appui long : menu de l'élément, dans une feuille qui monte du bas.
- Retour ferme d'abord la feuille, puis la page.

## Mots

Tutoiement, verbes d'action, phrases courtes. Le bouton dit ce qu'il fait, le message le confirme.

## Par application

- **Sindry Launcher** : référence, rien à changer. Ses pages restent à 46 %, validées telles quelles.
- **Sindry Wallpapers** : alignée depuis la 0.2.0, habillage seulement. Poignées de découpe et cadre
  de sélection de la couleur `accent` : blancs en Verre flouté, jaunes en Encre.
- **Sindry Explorer** : tuiles et listes dans ce style, sans les couleurs de FX. La page Web Access
  ouverte sur l'ordinateur suit aussi cette charte et ses trois apparences, avec un bureau complet
  (fenêtres, barre des tâches, menu).
- **Sindry News** : même présentation des articles que la page d'actualités du launcher
  (`ui/NewsPage.kt`) : on passe de l'une à l'autre sans changer d'univers.

Un besoin que ce guide ne couvre pas, ou un changement de style : passer par la centrale, pour que
toutes les applications suivent.
