# Ce que Sindry News fournit au launcher

La page d'actualités fait partie de Sindry Launcher. Sindry News choisit **quoi** afficher
(thèmes, sources préférées ou bloquées), le launcher s'occupe de l'affichage.

Sans Sindry News, ou si elle ne répond pas (refus, erreur, 20 secondes dépassées), le launcher
utilise son fil standard. Une réponse vide est une réponse : tout peut être masqué. Le launcher
affiche alors une page vide, avec de quoi changer les thèmes ou ouvrir Sindry News. Quand elle
signale un changement (`notifyChange`), il relit ses articles tout de suite si la page est à
l'écran, sinon à sa prochaine ouverture.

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

## Les options

La page d'actualités du launcher propose aussi de changer les réglages de Sindry News, par
`ContentProvider.call()` sur `content://io.github.burnout293.news.feed` (contrat version 1, depuis
la 0.2.0 des deux applications). La réponse est un `Bundle` avec `ok` (booléen) et, si `ok` est faux,
`message` : une phrase courte en français, à afficher.

| Méthode | Argument | Extras | Réponse ou effet |
|---|---|---|---|
| `options` | | | `version` (entier, 1), `methods` (String[]), `theme_ids` (String[]), `theme_names` (String[]), `theme_on` (boolean[]), même ordre |
| `tags` | lien de l'article | | `tags` (String[]) : les mots-clés de l'article |
| `more`, `less` | lien de l'article | `tags` (String[], au moins un) | met en avant ou masque ces tags |
| `hide_source` | nom de la source, comme dans la colonne `source` | | bloque ce média |
| `set_theme` | identifiant du thème | `on` (booléen) | affiche ou retire ce thème |
| `undo` | | | annule le dernier `more`, `less` ou `hide_source` si rien d'autre n'a changé, sinon `ok` faux |
| `refresh` | | | relit les fils, 20 secondes au plus |

- Méthode inconnue : `ok` faux, jamais d'exception. `notifyChange` sur `/articles` après tout changement.
- Le launcher n'affiche que ce qui figure dans `methods`. Sans réponse, il se comporte comme avec
  une ancienne version de Sindry News : les articles, sans les options.
- `call()` n'est **pas** protégé par `android:readPermission` : Sindry News vérifie elle-même la
  permission au début de chaque appel.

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
