# Notes d'analyse - Baiboly (fonctionnalités, utils, optimisation)

Date: 2026-11-28  
Portée: analyse statique du dépôt (aucune modification de code fonctionnel).  
Package application: `com.fa.baiboly`

## 1. Résumé exécutif

- Le ralentissement signalé sur l'affichage des définitions du dictionnaire est très probablement dû à la **liaison automatique des mots** (`ReadingLinks.apply`) exécutée sur le **thread UI** après chargement des données.
- Les données sont déjà lues en arrière-plan dans `DictionaryDetailActivity.loadEntry()` (`getById`, `countOccurrences`, `getOccurrences`, `getWordIndex`). Le coût visible arrive surtout au moment de `bind()` / `ReadingLinks.apply()`.
- Les définitions les plus longues sont très volumineuses (jusqu'à ~103 808 caractères / ~15 841 mots pour "JESOSY KRISTY"), ce qui rend la liaison mot-à-mot coûteuse.
- Optimisation recommandée (sans changer le comportement): afficher d'abord le texte brut/formaté, puis calculer les liens en arrière-plan et appliquer le `SpannableString` résultant sur le thread UI quand il est prêt.

## 2. Vérifications effectuées

### 2.1 Fichiers inspectés

- `app/src/main/java/com/fa/baiboly/ui/dictionary/DictionaryDetailActivity.java`
- `app/src/main/java/com/fa/baiboly/data/dictionary/DictionaryService.java`
- `app/src/main/java/com/fa/baiboly/ui/common/ReadingLinks.java`
- `app/src/main/java/com/fa/baiboly/ui/common/ReadingTypography.java`
- `app/src/main/java/com/fa/baiboly/data/parser/BibleRefParser.java`
- `app/src/main/res/layout/activity_dictionary_detail.xml`
- Recherches `code_search` sur `ReadingLinks.apply/applyBible` et spans cliquables.

### 2.2 État Git observé

- `git status --short` montre un working tree déjà modifié (nombreux fichiers `M` + `?? app/src/main/java/com/fa/baiboly/ui/common/ReadingTypography.java`).
- Aucune modification de code n'a été faite pendant cette analyse.

### 2.3 Données mesurées (base `app/src/main/assets/Baiboly_mg.db`, lecture seule)

Requête SQLite exécutée localement:

- `bible_dictionary`: **3167** entrées
- `dictionary_aliases`: **3** alias (index mots construit à partir des vedettes + alias)
- Longueur `definition`: moyenne **1290.33**, max **103808**, min **12**

Top 5 définitions les plus longues:

| id | Vedette | Caractères | Mots (approx.) | `:` refs | `jereo` |
|---:|---|---:|---:|---:|---:|
| 1780 | JESOSY KRISTY | 103808 | 15841 | 0 | 0 |
| 1781 | JESOSY KRISTY, Ny Personan'i | 79294 | 11999 | 0 | 0 |
| 1017 | FANATITRA | 54639 | 8320 | 0 | 2 |
| 1598 | ISRAELY | 46106 | 6902 | 0 | 0 |
| 808 | EGYPTA | 40588 | 6247 | 0 | 1 |

Interprétation: même sans beaucoup de références bibliques détectées par `:`/`jereo`, la liaison des mots du dictionnaire parcourt presque tout le texte.

## 3. Diagnostic performance - Dictionnaire

### 3.1 Flux après l'optimisation (`DictionaryDetailActivity`)

1. `loadEntry()` lance un `executor.execute(...)` pour `getById`, `countOccurrences`, `getOccurrences(PREVIEW_OCCURRENCES)`.
2. Retour UI via `mainHandler.post(...)` puis `bind(...)` : taille, justification, **texte brut affiché immédiatement** (`ReadingLinks.clear` + `setText`), aperçu des versets.
3. Toujours sur l'UI, `buildLinks(entry)` capture la couleur des liens puis soumet un second travail à l'executor.
4. En arrière-plan : `getWordIndex()` puis `ReadingLinks.build(...)`, qui produit un `ReadingLinks.Result` sans toucher à aucune vue.
5. Retour UI : `ReadingLinks.applyResult(...)` pose les spans et le touch listener si la fiche est toujours affichée.

Ancien flux (pour mémoire) : `getWordIndex()` et `ReadingLinks.apply(...)` étaient exécutés avant tout affichage, et `apply` faisait tout le calcul des spans sur le thread UI.

### 3.2 Cause probable

`ReadingLinks.apply(...)` effectue sur le thread UI:

- création d'un `SpannableString` sur tout le texte;
- détection des références bibliques via `BibleRefParser.detectReferences(source)`;
- détection des renvois `Jereo ...` (`findCrossReferences`);
- tokenisation de tous les mots (`WORD.matcher`) puis tentative de correspondance de 1 à 5 mots avec `dictWords` (`DictionaryService.getWordIndex()`);
- vérification de chevauchement avec `overlaps(...)` sur une liste de plages;
- création de `ClickableSpan` pour chaque lien;
- installation du touch listener.

Pour une définition de ~15k mots, cela représente un travail CPU important avant que l'utilisateur voie le texte final lié. Le ressenti est un délai à l'ouverture/affichage de la définition.

### 3.3 Points qui aggravent le coût

- **Très gros articles**: quelques entrées sont exceptionnellement longues.
- **Liaison dictionnaire complète**: pas seulement les références bibliques, mais aussi les mots/vedettes du dictionnaire.
- **Correspondance multi-mots**: jusqu'à `MAX_HEADWORD_WORDS = 5`.
- **`overlaps` linéaire**: le test de chevauchement parcourt `usedRanges`; avec beaucoup de spans, le coût peut augmenter.
- **Travail sur UI thread**: bloque l'affichage et les interactions pendant le calcul.

### 3.4 Ce qui est déjà bien

- Lecture DB et construction de l'index dictionnaire faites en arrière-plan.
- `DictionaryService` met en cache `wordIndex` (volatile) et a un cache borné pour les liens de versets.
- `ReadingTypography` centralise la justification (évite duplication).

### 3.5 Autres coûts à connaître

- **Premier accès à `getWordIndex()`**: construit une `HashMap` pour ~3167 vedettes + alias, avec normalisation et `String.matches(...)` par clé. C'est fait en arrière-plan, mais le tout premier affichage d'une fiche attend la fin de cette construction (coût unique par processus, pas par fiche).
- **Vedettes à casse significative (« toy »)**: `countOccurrences` et `getOccurrences` lisent tous les liens de la vedette (1158 `toy` + 139 `Toy`) avec jointure sur `bible_verses` pour filtrer par contexte. Coût spécifique à ces rares vedettes, pas au dictionnaire entier.
- **Aperçu des versets**: 3 lignes seulement (`PREVIEW_OCCURRENCES`), donc négligeable par rapport à la liaison du texte.

## 4. Optimisations appliquées et options examinées

### Option A - Implémentée : affichage immédiat + liaison asynchrone

**Idée**: afficher le texte de définition tout de suite, puis ajouter les soulignements après.

Mise en œuvre:
1. `ReadingLinks.build(...)` construit le `SpannableString` et ses `ClickableSpan` sans accéder à une vue ; `ReadingLinks.applyResult(...)` les pose ensuite sur le thread principal (`setText` + touch listener). `ReadingLinks.clear(...)` retire les liens avant l'affichage du texte brut.
2. `DictionaryDetailActivity.bind()` affiche immédiatement la définition brute avec la taille et la justification déjà réglées.
3. `DictionaryDetailActivity.buildLinks()` capture la couleur des liens sur l'UI, puis calcule `getWordIndex()` et les spans dans l'executor existant.
4. Le résultat n'est appliqué que si l'activité est vivante et si la fiche chargée correspond toujours (`dictId == id`).
5. Aucun indicateur de chargement ajouté : le texte brut suffit, conformément à l'option la plus simple.

Avantages:
- le contenu devient lisible immédiatement;
- conserve toutes les fonctionnalités de liens;
- changement localisé (`DictionaryDetailActivity` + petite adaptation de `ReadingLinks` pour produire un Spanned sans toucher directement la vue, ou méthode dédiée).

Points de vigilance:
- éviter d'appliquer un résultat obsolète si l'utilisateur ouvre vite une autre fiche;
- conserver la justification (appliquer avant le setText final; tester comportement Android O+/constructeurs);
- garder le handler de clics identique.

### Option B - Différer la liaison après premier rendu

- Afficher texte brut, puis `post`/`postOnAnimation`/`OnPreDrawListener` pour lancer la liaison.
- Plus simple, mais la liaison lourde peut encore bloquer l'UI juste après. Moins bon que l'Option A pour les très gros articles.

### Option C - Liaison progressive / par morceaux (plus complexe)

- Lier d'abord la partie visible, puis le reste par blocs.
- Meilleure fluidité sur très gros textes, mais complexité plus élevée (offsets, spans, recalcul, scroll).

### Option D - Cache de rendu par entrée

- Mettre en cache le `Spanned` ou une structure pré-calculée par `dictId` (taille limitée/LRU).
- Utile si l'utilisateur revient souvent sur la même fiche; ne supprime pas le premier coût.

### Option E - Implémentée : optimisations internes de `ReadingLinks`

- `overlaps(List<int[]>)` remplacé par un `boolean[]` de couverture (un booléen par caractère) : la recherche de chevauchement ne dépend plus du nombre de liens déjà posés. Sur une définition de 100 000 caractères et plusieurs milliers de liens, le coût passe d'un parcours de liste à une lecture bornée de quelques dizaines de cases.
- Plus de liste de plages en `int[]` : les bornes des tokens sont stockées dans deux tableaux d'entiers redimensionnés par doublement, donc plus un objet par mot.
- Les clés normalisées sont écrites dans un `StringBuilder` réutilisé (`normalizeRange`) au lieu de créer une sous-chaîne puis de la normaliser (`trim`, `replaceAll`) pour chaque tentative de mot.
- La sous-chaîne brute n'est allouée que lorsqu'un mot (ou une vedette multi-mots) a effectivement une fiche, c'est-à-dire pour une minorité des mots du texte.
- Les clés produites restent identiques à `normalizeTarget` : les bornes de tokens commencent et finissent sur des lettres, donc pas d'espaces ni de ponctuation finale à retirer.
- La détection Bible/`Jereo` est conservée à l'identique ; elle reste prioritaire sur les liens de dictionnaire.

## 5. Lecture biblique : texte simple puis liens (même principe que l'option A)

Le rendu d'une page de versets (`VerseTextRenderer`) construisait le texte et TOUS les liens en une seule passe synchrone, appelée par `VersePageFragment.loadAndDisplayVerses(...)`. Une page peut contenir une centaine de versets ; chaque verset déclenchait une lecture DB des liens (`getLinksForVerse`) et une détection de références bibliques sur le thread principal.

Nouveau flux :
1. `VerseTextRenderer.buildReadingBase(...)` construit le texte affichable immédiatement : cartes de chapitre, titres, numéros de versets, surlignages, favoris, marqueurs de sélection, annotations, et le réglage "un verset par ligne". Il ne pose aucun lien cliquable et mémorise seulement les cibles (`LinkTarget`).
2. `VersePageFragment` pose ce texte de base tout de suite (`setText`) et garde le touch listener des annotations.
3. Un executor dédié (`renderExecutor`, un thread par vue de page) appelle `RenderedText.withLinks()` : copie du `SpannableStringBuilder` de base puis ajout des références bibliques et des mots du dictionnaire, verset par verset.
4. Le résultat est reposé sur le thread principal avec un `setText` unique, uniquement si la vue existe encore et si la génération de rendu n'a pas changé (`renderGeneration`). Un changement d'onglet, de page ou de réglage invalide donc automatiquement un résultat obsolète.
5. `onDestroyView` incrémente la génération, arrête l'executor et détache le `TextView`.

Détails de comportement :
- le texte de base et le texte complet ont exactement la même longueur et la même mise en forme ; seuls les spans de liens apparaissent, donc pas de déplacement du scroll ni de re-layout visible ;
- les positions et identifiants de fiches sont figés dans les `LinkTarget` au moment du rendu de base, ce qui rend le calcul en arrière-plan sûr ;
- la lecture `isVersePerLine(context)` n'est plus refaite à chaque verset (une seule lecture de préférences par page) ;
- `buildReadingText(...)` reste disponible et délègue à `buildReadingBase(...).withLinks()` pour les appelants synchrones éventuels.

## 6. Navigation du bas : cause de la latence

### Causes identifiées

1. **Recréation des vues de fragments** : avec `NavOptions` (`restoreState`, `popUpTo`), chaque retour sur un onglet reconstruit la vue du fragment, donc réexécute son `onCreateView` / `onViewCreated`.
2. **Travail DB synchrone dans ces créations** : l'accueil relançait à chaque retour `loadPerikopa()` et `loadHistory()` sur le thread UI. `loadHistory()` faisait en plus une requête `fihiranaService.getSongById(...)` par entrée alors que le résultat n'était même pas utilisé. `onCreateView` puis `onResume` rechargeaient l'historique deux fois de suite.
3. **FihiranaFragment** : `setupCategorySelector()` lisait `getCategories()` puis `getSongCountByCategory()` sur le thread UI, en plus du chargement de fond `loadCategories()`. Le pavé numérique refaisait aussi `getSongCountByCategory()` à chaque touche.
4. **Barres en verre réappliquées** : `MainActivity.applyToolbarGlass(...)` est appelé à chaque destination, puis de nouveau depuis les callbacks d'insets et les `post` ; `AppBackgrounds.applyGlassBar(...)` refaisait à chaque fois décodage, flou et `setBackground` pour la toolbar et la barre de navigation.
5. **Décoration des cartes** : `AppBackgrounds.mappedPhotoFor(...)` ouvrait deux `obtainTypedArray` par carte et par écran, à chaque création de vue, pour un mapping de ressources qui ne change jamais.
6. **Animation de navigation** : le fondu `nav_fade_in` dure 220 ms ; il s'ajoute au délai de construction de la destination mais n'en est pas la cause principale.

### Optimisations appliquées

- **Accueil** : `loadPerikopa()` et `loadHistory()` s'exécutent maintenant sur un executor dédié (`homeExecutor`) ; seules les opérations de vue sont reposées sur le thread principal (`homeHandler`), avec garde `binding`/`isAdded()`. La requête `getSongById` inutile de l'historique est supprimée (le titre se déduit du type et de la référence). Le premier `onResume` ne recharge plus l'historique déjà chargé par `onCreateView`. `onDestroyView` annule les callbacks et `onDestroy` arrête l'executor.
- **Bug de thread corrigé au passage** : `loadAinaCard()` écrivait `binding.ainaDate` depuis un thread de fond ; le libellé est maintenant posé dans le `runOnUiThread` existant.
- **Fihirana** : `loadCategoriesAndSetup()` charge catégories ET compteur de la catégorie par défaut en une seule passe de fond, puis installe l'adaptateur, le skeleton et le sélecteur sur l'UI. Le nombre de chants de la catégorie courante est mémorisé (`selectedCategoryCount`), donc plus de requête DB par touche du pavé.
- **Barres en verre** : `applyGlassBar(...)` mémorise une clé (photo + taille + thème + rayons) dans le tag `tag_bg_bar` de la barre. Les appels redondants (même barre, même photo, même taille) ne refont plus rien.
- **Mapping des cartes** : `mappedPhotoFor(...)` garde un cache `SparseIntArray` carte -> photo, lu une seule fois par carte au lieu de deux `obtainTypedArray` par décoration.
- **Log de debug supprimé** : le log `GlassDbg` d'`applyScreen` (chaîne concaténée + dimensions) n'est plus exécuté à chaque création d'écran.

### Ce qui reste possible si la latence persiste

- Réduire la durée du fondu de navigation (220 ms) ou passer à une transition sans fondu.
- Prévisualiser le texte du dictionnaire dans la lecture biblique sans attendre `getLinksForVerse`, en découplant complètement la lecture des annotations de celles des liens.
- Conserver les fragments d'onglets vivants (show/hide) plutôt que de laisser Navigation recréer les vues, mais cela change la gestion du back stack des sous-écrans et demande une refonte plus large.

## 7. Plan de validation conseillé

- **Cas lent**: ouvrir `JESOSY KRISTY` (id 1780) et vérifier que le texte apparaît immédiatement.
- **Cas moyen**: ouvrir une définition moyenne (~1k chars) - pas de régression visible.
- **Liens**: vérifier liens dictionnaire, liens `Jereo ...`, références bibliques, ouverture vers verset/fiche.
- **Cas "Toy"**: vérifier que `Toy ny/izany/izay/izao/ity/itony/iny` n'est pas lié comme nom propre, mais que II Sam 8:9-10 / I Tantara 18:9-10 restent reconnus selon la règle actuelle.
- **Cycle de vie**: ouvrir une fiche, revenir vite, ouvrir une autre fiche - aucun lien obsolète appliqué.
- **Justification/taille**: vérifier le rendu avec justification activée/désactivée et différentes tailles.
- **Perf**: comparer temps avant/après avec logs simples (`SystemClock.elapsedRealtime()`) autour de `ReadingLinks.apply`.

## 8. Carte des fonctionnalités / utils observés

### 8.1 Dictionnaire

- `DictionaryService`: accès SQLite, recherche, entrées, index mots, occurrences, comptage, règle de casse/contextuelle pour vedettes sensibles (`toy`).
- `DictionaryDetailActivity`: fiche mot, définition liée, aperçu versets, bouton vers liste complète, titre animé dans toolbar.
- `ReadingLinks`: détection/liens références bibliques + renvois `Jereo` + mots dictionnaire; gestion clic manuelle pour préserver justification. API séparée en `build(...)` (calcul hors UI), `applyResult(...)` (pose sur la vue) et `clear(...)` (retire les liens).
- `ReadingTypography`: centralise break strategy/hyphenation/justification.
- `BibleRefParser`: parsing/détection robuste des références bibliques (utilisé par plusieurs écrans).

### 8.2 Lecture / affichage

- Activités lecture/méditation (`MofonainaActivity`, `AinaOfDayActivity`, `VersesActivity`, etc.) utilisent des composants communs pour liens, justification, barres edge-to-edge.
- `EdgeBars`: gestion transparente/translucide des barres système et insets.

### 8.3 Notes / rich text

- `NoteDbHelper`, `NoteRepository`, `NoteService`, `RichEditText`, `RichTextCodec`: stockage et édition riche des notes.
- Marqueurs fonctionnels conservés: `☐/☑` (cases) et icône `📌` dans UI notes selon mémoire de travail; à revoir seulement si politique produit le demande.

### 8.4 Transfert / téléchargement / contenu

- Packages `transfer`, `download`, `fihirana`, `fanekena`, `litorjia`, `perikopa`, `history`: fonctionnalités de contenu, import/export/transfert et navigation.

## 9. Idées / améliorations futures (hors perf immédiate)

- **Mesure perf instrumentée**: ajouter un mode debug/log pour temps de chargement définition, temps `getWordIndex`, temps `apply`.
- **Pré-calcul hors runtime**: si le coût reste élevé, envisager une table/index pré-calculé de spans ou d'offsets de liens pour les définitions (à peser: taille DB, complexité génération).
- **Tests ciblés**: ajouter tests JVM pour `DictionaryService.isDictionaryFormAccepted` contexte `Toy` et pour la logique pure de parsing/lien là où possible.
- **Politique emojis/icônes**: les emojis fonctionnels restants (`☐/☑`, `📌`) peuvent être remplacés par icônes/textes si l'objectif est "zéro emoji", mais seulement avec validation UX.
- **Observabilité UX**: pour gros articles, afficher immédiatement le squelette/texte puis indiquer subtilement que les liens sont en cours (si nécessaire).

## 10. Limites de cette analyse

- Analyse basée sur lecture de code et mesures SQLite ; pas de profilage Android runtime (trace CPU, systrace, Perfetto) dans cet environnement.
- Aucune mesure sur appareil ou émulateur : les gains décrits sont structurels (travail retiré du thread UI, allocations supprimées) et ne sont pas chiffrés.
- Vérification effectuée : `./gradlew :app:compileDebugJavaWithJavac` réussit après les modifications. Aucun test instrumenté ni lancement d'application n'a été fait.
