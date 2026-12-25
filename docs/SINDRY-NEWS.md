# Ce que Sindry News devra fournir au launcher

La page d'actualités fait partie de Sindry Launcher. Sindry News choisit **quoi** afficher
(thèmes, sources préférées ou bloquées), le launcher s'occupe de l'affichage.

Sans Sindry News, ou si elle ne répond pas, le launcher utilise son fil standard.

## Le contrat

| | |
|---|---|
| Identifiant de l'application | `io.github.burnout293.news` |
| Fournisseur de contenu | `io.github.burnout293.news.feed` |
| Adresse lue | `content://io.github.burnout293.news.feed/articles` |

Une ligne par article, déjà triée et filtrée, dans l'ordre d'affichage :

| Colonne | Type | |
|---|---|---|
| `title` | texte | titre |
| `source` | texte | nom du média |
| `link` | texte | adresse `https` de l'article |
| `time` | entier | date de parution, en millisecondes depuis 1970 |
| `image` | texte ou vide | adresse `https` de l'image |
| `theme` | texte ou vide | thème, affiché avant la source |

## Protéger ces données

Les thèmes choisis en disent long sur quelqu'un. Le fournisseur devra exiger une permission de
niveau `signature` : seules les applications signées avec **la même clé** pourront le lire.
Sindry Launcher et Sindry Wallpapers partagent déjà la leur.

```xml
<permission android:name="io.github.burnout293.news.READ" android:protectionLevel="signature" />
<provider
    android:name=".FeedProvider"
    android:authorities="io.github.burnout293.news.feed"
    android:exported="true"
    android:readPermission="io.github.burnout293.news.READ" />
```

Le launcher devra alors déclarer `<uses-permission android:name="io.github.burnout293.news.READ" />`.

## Quand Sindry News sera téléchargeable

Mettre son adresse dans `NewsRepository.SINDRY_NEWS_PAGE`. Tant qu'elle est vide, le launcher
n'affiche pas l'invitation à la télécharger.
