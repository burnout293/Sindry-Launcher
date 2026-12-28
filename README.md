# Sindry Launcher

Un écran d'accueil Android à ta façon : disposition libre, une application dans plusieurs
catégories, un glissé différent dans chaque direction. Usage personnel, sans compte ni publicité.

## Ce qu'il fait

| | |
|---|---|
| **Accueil** | six dispositions : Cadre (placement libre, widgets), Arc, Fleur, Grille, Minimaliste, Sans menu (toutes les applications sur l'accueil) |
| **Glisser sur une icône** | une action par direction : application, raccourci interne, groupe, action du launcher |
| **Gestes** | double appui, un ou deux doigts vers le haut ou le bas, tous réglables, dont verrouiller l'écran |
| **Applications** | rangées seules par catégorie, catégories modifiables, applications à renommer, une application dans autant de catégories qu'on veut, tri récentes, A à Z ou personnalisé, dossiers |
| **Recherche** | contacts, applications et leurs raccourcis, web, calculs, réglages du téléphone |
| **Actualités** | page de gauche, articles de Sindry News si elle est installée, avec ses thèmes et ses sources à régler sur place, sinon fil standard ([contrat](docs/SINDRY-NEWS.md)) |
| **Icônes** | packs du Play Store, plus de 22 000 icônes et logos libres dans l'application (recherche en français, sans Internet), blanc automatique pour les autres, pastilles, choix appli par appli |
| **Style des icônes** | un seul réglage pour toutes : taille, épaisseur du trait (Sindry Icon Pack), couleur, dégradé, teintes du fond d'écran ou de l'appli, fond, ombre, halo, relief, animations ; styles prêts et styles à soi. Partagé avec l'Atelier de Sindry Icon Pack quand c'est le pack choisi |
| **Mises à jour** | depuis les versions publiées ici : automatique (écran éteint), prévenir ou ne rien faire ; données mobiles au choix |
| **Et aussi** | applications cachées derrière l'empreinte, sauvegarde dans un fichier, trois styles |

## Installer

1. Ouvre le fichier `.apk` sur le téléphone.
2. Au premier lancement, la **mise en route** propose chaque étape : accueil par défaut, pack
   d'icônes, pastilles, verrouillage, contacts. Toutes sont facultatives.

**« Paramètre restreint »** : depuis Android 13, une application installée hors du Play Store ne
peut pas activer l'accès aux notifications ni l'accessibilité tout de suite. Ouvre *Infos de
l'application*, touche ⋮ en haut à droite, puis **Autoriser les paramètres restreints**.

**« Application non installée »** : certains téléphones refusent une application hors du Play Store
qui déclare un service d'accessibilité ou un accès aux notifications. La **version légère** n'a ni
l'un ni l'autre : tout y est, sauf le verrouillage par geste et les pastilles. Les deux versions
ont la même signature : on passe de l'une à l'autre sans désinstaller, donc sans perdre ses réglages.

Pour revenir à ton ancien launcher : *Paramètres > Applications par défaut > Application d'accueil*.

## Ranger l'accueil

| Pour | Fais |
|---|---|
| **Déplacer** une icône ou un widget | maintiens-le, puis glisse sans relâcher |
| **Ouvrir son menu** | maintiens, puis relâche sans bouger |
| **Le retirer** | glisse-le jusqu'au bord haut ou bas : le bord devient une *Corbeille*, relâche dedans |
| **Changer la taille** d'un widget | maintiens, relâche, puis tire un des quatre côtés. Touche à côté pour finir |
| **Garder le même écart** | dans une colonne ou une rangée, l'icône s'accroche au même écart que ses voisines ; des repères montrent les écarts égaux |
| **Tout régulariser d'un coup** | maintiens un endroit vide > *Ranger l'accueil* > *Espacer régulièrement* (annulable). Un grand vide laissé entre deux groupes est conservé |

Le placement libre, les widgets et l'espacement concernent la disposition *Cadre* ; les autres
rangent les icônes toutes seules, dans l'ordre que tu leur donnes.

## Autorisations

| Autorisation | Pour quoi | Obligatoire |
|---|---|---|
| Accessibilité | verrouiller l'écran sans perdre l'empreinte. Le service ne lit rien à l'écran | non |
| Accès aux notifications | compter les notifications. Leur contenu n'est ni lu ni gardé | non |
| Contacts, téléphone | la recherche, et l'appel direct si tu l'actives | non |
| Internet | actualités, suggestions de recherche et nouvelles versions. Rien d'autre | |
| État du réseau | attendre le Wi-Fi pour chercher une nouvelle version. Accordée d'office | |
| Installer des applis | installer les nouvelles versions de Sindry Launcher, et rien d'autre. Demandé quand tu choisis *Automatique* ou touches *Installer* | non |
| Notifications | annoncer une nouvelle version, et rien d'autre. Demandé quand tu choisis un comportement | non |

Pour chercher une nouvelle version, l'application interroge GitHub une fois par jour, sans rien envoyer
sur toi ni sur ton téléphone. Une version est refusée si son adresse, sa taille, son empreinte, son nom,
son numéro ou sa signature ne conviennent pas ; la version légère ne devient jamais la complète, ni l'inverse.
Sans le droit de notifier, l'annonce se fait une fois sur l'accueil.

## Avec Sindry Wallpapers

- Le geste « Fond suivant » change de fond. Dans Sindry Wallpapers, le réglage *Double appui* doit
  rester sur « Passer au fond suivant » : c'est par lui que le launcher passe.
- Le double appui du launcher ne change plus le fond par accident.
- Le style « Couleurs du fond » prend la teinte du fond en place.

## Construire

JDK 17 ou plus récent et SDK Android.

```bash
./gradlew assembleDebug        # essai
./gradlew assembleRelease      # version signée, avec release.jks et keystore.properties
./gradlew assembleLight        # version légère, sans accessibilité ni notifications
./gradlew testDebugUnitTest lintDebug
```

La clé de signature est **la même** que celle de Sindry Wallpapers. Elle n'est jamais dans les
sources : garde-la à part, sans elle une mise à jour ne s'installe plus.

### Publier avec GitHub

Une seule fois : enregistre le secret `SIGNATURE_ZIP` (le fichier de la clé, en base64) dans
*Settings > Secrets and variables > Actions*. Un secret est chiffré et n'est montré à personne ; la clé,
elle, ne va jamais dans les fichiers du dépôt ni dans une version publiée.

Ensuite, à chaque version : onglet *Actions*, *Publier*, *Run workflow*. GitHub teste, signe, contrôle
et publie la version écrite dans `app/build.gradle.kts`, avec le texte de `nouveautes/<version>.md` s'il
existe. Les lignes de ce fichier qui commencent par « - » s'affichent aussi dans Réglages > Mises à jour. Il garde les 3 derniers correctifs, la dernière version de la mineure précédente et celle de la
majeure précédente. Une version déjà publiée n'est jamais remplacée.

## Le code

| Dossier | Rôle |
|---|---|
| `home/` | placement des icônes (`Placement.kt`), alignement et écarts (`Magnet.kt`), gestes (`HomeGestures.kt`), widgets |
| `apps/` | applications installées, catégories automatiques, raccourcis |
| `icons/` | packs d'icônes, leur recherche (`PackCatalogue.kt`), notes gardées d'un démarrage à l'autre (`PackNotes.kt`), lien facultatif avec Sindry Icon Pack (`SindryPack.kt`, et `StyleLink.kt` pour le style commun ; contrat dans `docs/LAUNCHER.md` de son dépôt), bibliothèque (`IconLibrary.kt`, fichiers écrits par `tools/icons.mjs`) dessin des icônes (`IconLoader.kt`) et leur style (`IconPaint.kt`, `LineVector.kt`) |
| `search/`, `news/` | recherche, fil d'actualités |
| `system/` | verrouillage, pastilles, lien avec le fond d'écran |
| `update/` | nouvelles versions depuis GitHub, sans lien avec le reste ([reprise dans une autre appli](app/src/main/java/io/github/burnout293/launcher/update/README.md)) |
| `link/`, `CoreLink.kt` | lien avec Sindry Core, facultatif ([contrat repris de Core](app/src/main/java/io/github/burnout293/launcher/link/README.md)) |
| `ui/` | navigation entre les pages (`Shell.kt`), écrans et panneaux |
| `data/` | toute la configuration, dans un seul fichier JSON |

Composants : AndroidX et Kotlin (Apache 2.0), icônes [Lucide](licences/Lucide-ISC.txt) (ISC),
[Tabler](licences/Tabler-MIT.txt) et [Phosphor](licences/Phosphor-MIT.txt) (MIT),
[Material Design Icons](licences/MaterialDesignIcons-Apache-2.0.txt) (Apache 2.0), logos
[Simple Icons](licences/SimpleIcons-CC0.txt) (CC0 ; les marques restent à leurs propriétaires),
police [Archivo](licences/Archivo-OFL.txt) (OFL 1.1).
