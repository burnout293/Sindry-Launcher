# Ce que Sindry News fournit au launcher

La page d'actualités fait partie de Sindry Launcher. Sindry News choisit **quoi** afficher
(thèmes, sources préférées ou bloquées), le launcher s'occupe de l'affichage.

Sans Sindry News, si elle ne renvoie aucun article ou si elle ne répond pas en 20 secondes, le
launcher utilise son fil standard. Quand elle signale un changement (`notifyChange`), il relit ses
articles à la prochaine ouverture de la page.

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

Les thèmes choisis en disent long sur quelqu'un. Le fournisseur exige une permission de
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

Le launcher déclare `<uses-permission android:name="io.github.burnout293.news.READ" />` depuis la 0.1.2.

## Quand Sindry News sera téléchargeable

Mettre son adresse dans `NewsRepository.SINDRY_NEWS_PAGE`. Tant qu'elle est vide, le launcher
n'affiche pas l'invitation à la télécharger.
