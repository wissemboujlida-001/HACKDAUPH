# Construis l'application « Nutq » (نُطق) de zéro

Tu es un développeur Python expérimenté. Construis une application complète et fonctionnelle à partir de cette spécification. Les textes affichés, les seuils et les listes de mots sont à reprendre **exactement**. Écris le code, les commentaires et l'interface en français (avec l'arabe voyellé indiqué). À la fin, lance les tests, démarre l'application et vérifie chaque critère de la section 13.

---

## 1. But

Nutq est un coach de prononciation et de lecture pour enfants, en **français** et en **arabe standard** (contexte tunisien). L'enfant lit un mot ou une phrase à voix haute. L'application dit **quel son** est raté, **dans quel mot**, **pourquoi** (traits articulatoires), et donne un conseil simple dans la langue choisie.

Principes :
- Elle ne pose **aucun diagnostic** et ne remplace pas l'orthophoniste.
- On choisit une langue, et tout l'exercice se fait dans cette langue. **Pas de test croisé** entre les deux langues.
- Le **mot entier** doit être bien dit pour obtenir « Bravo » : tous les sons sont jugés de la même façon. Le son travaillé sert seulement à choisir le conseil et à suivre la progression.
- Une erreur est toujours **montrée dans le mot**, à l'endroit exact où elle a été faite.
- Dans le doute, sur n'importe quel son, on fait répéter : on n'accuse pas.
- Le bruit de fond est baissé **sans refabriquer la voix**, et l'enfant peut toujours réécouter son enregistrement d'origine.
- On ne perd jamais d'étoile.
- Les données restent sur l'ordinateur. Aucun enregistrement d'enfant n'est envoyé à une API.

## 2. Technologies

- Windows, **Python 3.12**, environnement `.venv`.
- **Streamlit ≥ 1.68** (nécessaire pour `sample_rate` dans `st.audio_input` et `unsafe_allow_javascript` dans `st.html`).
- `numpy`, `torch`, `transformers>=4.40`, `huggingface_hub`, `librosa`, `soundfile`, `pytest`, `edge-tts`.
- Reconnaissance de **phonèmes** par wav2vec2 (CTC), en local. N'utilise **pas** Whisper ni un modèle de mots : il « corrigerait » l'erreur de l'enfant.

| Langue | Modèle Hugging Face |
|---|---|
| `fr` | `Cnam-LMSSC/wav2vec2-french-phonemizer` |
| `ar` (et secours) | `facebook/wav2vec2-xlsr-53-espeak-cv-ft` |

## 3. Arborescence

```
app.py                      interface Streamlit
nutq/__init__.py
nutq/bruit.py               réduction de bruit douce
nutq/recognizer.py          audio → phonèmes, détection de voix
nutq/phonetics.py           normalisation des symboles, traits, coûts
nutq/align.py               alignement attendu / entendu
nutq/preuve.py              preuve d'une faute (probabilités du modèle)
nutq/analyse.py             erreurs, conseils, analyse mot et phrase
nutq/lettres.py             quelles lettres écrivent quel son, erreur montrée dans le mot
nutq/lexique.py             lecture des listes de mots
nutq/bkt.py                 progression de l'enfant
nutq/jeu.py                 étoiles et coffres
nutq/voix.py                voix modèle (edge-tts) avec cache
data/lexique_fr.json, data/lexique_ar.json
data/enfants/               {prenom}.json et {prenom}_jeu.json
data/recordings/            fichiers .wav + manifest.csv
data/audio_cache/           MP3 de la voix modèle
data/videos/                vidéos modèles (facultatif)
scripts/test_faisabilite.py
tests/test_moteur.py
installer.bat, lancer.bat, requirements.txt, .gitignore, README.md
```

`.gitignore` : `.venv/`, `__pycache__/`, `*.pyc`, `.env`, `data/enfants/`, `data/recordings/*.wav|*.mp3|*.m4a`, `data/recordings/resultats.csv`, `data/audio_cache/`.

## 4. Listes de mots

Format JSON : `{"langue": "fr", "sons": {"ʃ": {"nom": "ch", "video": "(facultatif)", "video_source": "(facultatif)", "mots": [{"mot": "chat", "api": ["ʃ","a"]}], "phrases": [{"texte": "…", "mots": [{"mot": "Le", "api": ["l","ə"]}]}]}}}`.

Ci-dessous, chaque symbole séparé par une espace est un élément de la liste `api`.

### Français

**ʃ** (nom « ch ») : chat = ʃ a ; chapeau = ʃ a p o ; cheval = ʃ ə v a l ; vache = v a ʃ ; bouche = b u ʃ ; mouche = m u ʃ
Phrase « Le chat cherche la vache » : Le = l ə ; chat = ʃ a ; cherche = ʃ ɛ ʁ ʃ ; la = l a ; vache = v a ʃ

**s** (« s ») : sac = s a k ; soleil = s ɔ l ɛ j ; souris = s u ʁ i ; tasse = t a s ; glace = g l a s ; poisson = p w a s ɔ̃
Phrase « Le sac de Sami » : Le = l ə ; sac = s a k ; de = d ə ; Sami = s a m i

**k** (« k ») : café = k a f e ; canard = k a n a ʁ ; coq = k ɔ k ; école = e k ɔ l ; lac = l a k ; sac = s a k
Phrase « Le coq court au lac » : Le = l ə ; coq = k ɔ k ; court = k u ʁ ; au = o ; lac = l a k

**ʁ** (« r ») : rat = ʁ a ; rouge = ʁ u ʒ ; robe = ʁ ɔ b ; carotte = k a ʁ ɔ t ; girafe = ʒ i ʁ a f ; poire = p w a ʁ
Phrase « Le rat rit » : Le = l ə ; rat = ʁ a ; rit = ʁ i

**b** (« b ») : bébé = b e b e ; ballon = b a l ɔ̃ ; bol = b ɔ l ; bus = b y s ; robe = ʁ ɔ b ; tube = t y b
Phrase « Bébé boit au bol » : Bébé = b e b e ; boit = b w a ; au = o ; bol = b ɔ l

**f** (« f ») : feu = f ø ; fille = f i j ; phoque = f ɔ k ; café = k a f e ; girafe = ʒ i ʁ a f ; neuf = n œ f
Phrase « La fille fait du feu » : La = l a ; fille = f i j ; fait = f ɛ ; du = d y ; feu = f ø

### Arabe (toujours voyellé)

**ʃ** (« ش ») : شَمْس = ʃ a m s ; فَرَاشَة = f a r aː ʃ a ; كَبْش = k a b ʃ ; رِيش = r iː ʃ
Phrase « شَرِبَ شَادِي الشَّايَ » : شَرِبَ = ʃ a r i b a ; شَادِي = ʃ aː d iː ; الشَّايَ = a ʃ aː j a

**s** (« س ») : سَمَك = s a m a k ; فَرَس = f a r a s ; كُرْسِيّ = k u r s i j ; جَرَس = dʒ a r a s
Phrase « جَلَسَ سَمِيرٌ » : جَلَسَ = dʒ a l a s a ; سَمِيرٌ = s a m iː r u n

**k** (« ك ») : كِتَاب = k i t aː b ; كَلْب = k a l b ; سَمَك = s a m a k ; مَلِك = m a l i k
Phrase « كَتَبَ كَرِيمٌ » : كَتَبَ = k a t a b a ; كَرِيمٌ = k a r iː m u n

**r** (« ر ») : رُمَّان = r u m aː n ; سُكَّر = s u k a r ; نَمِر = n a m i r ; رِيش = r iː ʃ
Phrase « رَسَمَ رَامِي » : رَسَمَ = r a s a m a ; رَامِي = r aː m iː

**l** (« ل ») : لَبَن = l a b a n ; فِيل = f iː l ; جَمَل = dʒ a m a l ; لَيْمُون = l a j m uː n
Phrase « أَكَلَتْ لَيْلَى » : أَكَلَتْ = ʔ a k a l a t ; لَيْلَى = l a j l aː

**t** (« ت ») : تَمْر = t a m r ; بَيْت = b a j t ; تُوت = t uː t ; كِتَاب = k i t aː b
Phrase « تَمْرٌ وَتُوتٌ » : تَمْرٌ = t a m r u n ; وَتُوتٌ = w a t uː t u n

`lexique.py` : `charger(langue)` (avec `lru_cache`), `sons_disponibles`, `mots_du_son`, `phrases_du_son`.

## 5. Phonétique (`phonetics.py`)

**`normaliser(symbole, langue)`**, dans cet ordre :
1. Normalisation Unicode NFD, puis retrait des marques combinantes (catégorie `Mn`, dont le tilde nasal) et de : ː ˑ ˈ ˌ ͡ ‿ ˤ ˠ ʰ ʲ ʷ.
2. Équivalences communes : ɡ→g ; dʒ, ʤ→ʒ (ج tunisien) ; ʧ→tʃ ; ɑ æ ɐ ʌ→a ; ɒ ɤ ɔ→o ; ɜ ɘ ɛ ə→e ; ɞ ø ɵ→œ ; ʏ→y ; ɯ ʊ→u ; ɨ ɪ→i ; ɫ→l.
3. Français : r ʀ ɾ χ ɹ→ʁ (tous les « r » sont acceptés). Arabe : ɾ ʀ ɹ→r ; ɣ→ʁ (ر et غ restent deux sons différents).
4. Une consonne doublée (« ʃʃ ») devient simple. Un symbole vide après nettoyage est ignoré.

**Voyelles** : a e i o u y œ.

**Voyelles nasales** (français) : « chant » n'est pas « chat ». Le modèle français écrit la voyelle, puis le tilde U+0303 comme un symbole à part. `normaliser` retire ce tilde ; garde donc `est_nasale(symbole, langue)` et les noms a→ɑ̃, e→ɛ̃, o→ɔ̃, œ→œ̃ pour comparer et afficher.

**Diphtongues** : le modèle multilingue écrit parfois deux sons en un symbole. Découpe aɪ→a j ; eɪ→a j ; ɔɪ→o j ; aʊ→a w ; oʊ→o (بَيْت est entendu « b aɪ t »).

**Traits** (lieu, mode, voisé V / non voisé N) :
- p bilabial occlusive N ; b bilabial occlusive V ; m bilabial nasale V
- f labiodental fricative N ; v labiodental fricative V
- θ dental fricative N ; ð dental fricative V
- t alvéolaire occlusive N ; d alvéolaire occlusive V ; s alvéolaire fricative N ; z alvéolaire fricative V ; n alvéolaire nasale V ; l alvéolaire latérale V ; r alvéolaire roulée V
- ʃ postalvéolaire fricative N ; ʒ postalvéolaire fricative V ; tʃ postalvéolaire affriquée N
- j palatal approximante V ; ɲ palatal nasale V ; ɥ palatal approximante V ; w vélaire approximante V
- k vélaire occlusive N ; g vélaire occlusive V ; x vélaire fricative N
- ʁ uvulaire fricative V ; q uvulaire occlusive N
- ħ pharyngal fricative N ; ʕ pharyngal fricative V ; h glottal fricative N ; ʔ glottal occlusive N

**Ordre des lieux**, d'avant en arrière : bilabial, labiodental, dental, alvéolaire, postalvéolaire, palatal, vélaire, uvulaire, pharyngal, glottal.

**Coût de substitution** : identiques 0 ; deux voyelles 0,5 ; voyelle contre consonne 1,0 ; trait inconnu 0,8 ; sinon 0,2 + min(0,3 ; 0,1 × écart de lieu) si le lieu diffère + 0,25 si le mode diffère + 0,15 si le voisement diffère, plafonné à 0,65.

**Sons absents** (sert au champ `langue_seconde` d'une erreur). Absents de l'arabe : p v y œ e o ɲ ɥ. Absents du français : ħ ʕ q x θ ð h ʔ r.

## 6. Alignement (`align.py`)

Needleman-Wunsch, coût d'un oubli = **0,7**, coût d'un ajout = **0,69** (à égalité, « un son ajouté puis le bon son » est préféré à « un son oublié »). Chaque paire contient `attendu`, `entendu`, `i_attendu`, `i_entendu`, `hors_mot`, et une opération : `correct`, `substitution`, `oubli`, `ajout` ou `hors_mot`.

Mode **semi-global** (toujours utilisé) : les sons entendus avant et après le mot sont gratuits et marqués `hors_mot`.

**Correction obligatoire aux deux bouts du mot.** Pour « choix » (ʃ w a) dit à la place de « chat » (ʃ a), l'algorithme jette le bon « ʃ » et prend « w » pour un « ch » raté. Donc :
- si le premier son attendu est substitué ou oublié, et qu'il a été entendu correctement au plus **2** sons plus tôt, garde ce bon son et transforme les sons situés entre les deux en `ajout` ;
- même chose à la fin : « kaldb » pour « kalb », c'est un « d » ajouté, pas un « b » remplacé par « d ».

## 7. Audio et reconnaissance (`recognizer.py`, `bruit.py`)

### Chaîne de traitement

Enregistrement 48 kHz → lecteur « Ta voix » (fichier exact) → réduction de bruit → second lecteur → présence d'une voix ? (mesurée sur l'**original**) → 16 kHz → zone de parole et volume → modèle.

1. **`lire_audio(source, sr=16000)`** : chemin, bytes ou fichier → signal mono, **volume d'origine**.
2. **`nettoyer(source)`** : lit à 48 kHz et applique `reduire_bruit`. À cette qualité, les aigus du « s » et du « ch » sont conservés.
3. **`mesurer_voix(signal)` → (niveau, contraste)** en dB, à 16 kHz. Niveau = volume RMS de la fenêtre de 100 ms la plus forte (pas de 10 ms). Contraste = niveau − 15ᵉ centile des volumes sur fenêtres de 25 ms. Signal de moins de 0,2 s → (−120, 0).
4. **`voix_presente(niveau, contraste, niveau_habituel=None)`** : faux si niveau < **−55 dB**, si contraste < **16 dB**, ou si le niveau est plus de **15 dB** sous la voix habituelle de l'enfant.
5. **`pour_le_modele(propre)`** : passe à 16 kHz, garde la zone de parole (`librosa.effects.split`, `top_db=30` ; morceaux dont l'énergie ≥ 25 % du plus fort ; marge 0,15 s), puis normalise le pic à 0,9.
6. **`charger_audio(source)`** = `pour_le_modele(nettoyer(source))`, pour le script de faisabilité. **`en_wav(signal)`** : WAV 48 kHz 16 bits en mémoire, pour le second lecteur.
7. **`ReconnaisseurPhonemes(modele)`** : `Wav2Vec2FeatureExtractor` + `Wav2Vec2ForCTC`, CUDA si disponible. Lis `vocab.json` directement avec `hf_hub_download` (évite eSpeak sous Windows). `transcrire` retourne `[]` si le signal fait moins de 0,1 s, sinon une `Ecoute` (section 8) : les sons **et** la matrice de probabilités.
8. **Décodage CTC glouton** : fusionne les trames répétées, retire les blancs, les symboles `<…>`, `|` et l'espace. Chaque son est un `SonEntendu(son, proba moyenne, debut, fin)`, une trame = 20 ms. Un tilde isolé est rattaché à la voyelle d'avant (ɑ puis ̃ → ɑ̃). Les diphtongues sont découpées.

### Réduction de bruit douce : `reduire_bruit(signal, sr)`

Filtre de Wiener. Il baisse le bruit de fond, il n'ajoute et ne remplace aucun son, et la durée ne change pas.

1. Transformée de Fourier à court terme : fenêtres de **32 ms**, pas de **8 ms**. Signal nul ou plus court que 64 ms : retourne-le tel quel.
2. Portrait du bruit = puissance moyenne de chaque fréquence quand personne ne parle : tranches situées avant et après la parole (tranches à moins de **25 dB** de la plus forte, avec 50 ms de marge). Ignore les zéros numériques. S'il reste moins de 20 tranches, prends les 20 % les plus calmes. Lisse le logarithme sur 5 fréquences voisines.
3. Rapport = puissance / (bruit × **1,5**).
4. Pour chaque tranche : estime = **0,9** × voix précédente + 0,1 × max(rapport − 1 ; 0) ; gain = estime / (1 + estime) ; voix = gain² × rapport. Fais le calcul dans les deux sens du temps et garde le plus grand gain : le début et la fin de chaque son sont protégés.
5. Gain minimal **0,4** : le bruit baisse de 8 dB au plus. C'est ce qui protège la voix.

**Pièges à éviter (problèmes déjà rencontrés) :**
- Vérifie la présence de voix sur le signal d'origine, **avant** de normaliser le volume. Sinon le bruit de la salle devient aussi fort qu'une voix et le modèle y « entend » des sons.
- **Ne renforce pas la réduction de bruit.** Un filtre plus fort semble plus propre à l'oreille, mais il abîme « f », « s » et « ch » et n'améliore pas la reconnaissance.
- N'utilise pas la réduction de bruit du navigateur ni un modèle qui « restaure » la parole : il corrigerait la prononciation de l'enfant.

## 8. Analyse (`preuve.py`, `analyse.py`, `lettres.py`)

### La preuve d'une faute (`preuve.py`)

La certitude du modèle sur un son ne suffit pas pour accuser. Pour chaque différence, compare deux versions **sur le même enregistrement** :

> preuve = log P(audio | ce qui a été entendu) − log P(audio | la même chose avec ce son corrigé)

Exemple : « ʃ a t o » contre « ʃ a p o ». 0 : les deux se valent ; 2 : 7 fois plus probable ; 3 : 20 fois ; 5 : 150 fois.

- P(audio | suite de sons) se calcule avec l'algorithme « forward » du CTC, en logarithmes (silence possible entre deux sons, obligatoire entre deux sons identiques).
- Avant le calcul, additionne les probabilités des symboles qui ont la même forme normalisée (r, ʀ, ʁ…). Le blanc et les symboles spéciaux forment le silence. En français, le tilde a sa propre colonne : une voyelle nasale s'écrit « voyelle + tilde ». Probabilité minimale 1e-7.
- Zone comparée : du milieu entre le son d'avant et le premier son du mot, au milieu entre le dernier son et le suivant ; 0,24 s de marge s'il n'y a pas de voisin.
- Son inconnu du modèle → preuve 0.
- `Ecoute` est une liste de `SonEntendu` qui garde la matrice. Sans audio (tests) : preuve = log(p / (1 − p)) + 2,5 avec p la certitude du son ; un oubli vaut 99.

### Seuils

| Constante | Valeur | Rôle |
|---|---|---|
| PREUVE_REMPLACE | 3 | son remplacé (« château » pour « chapeau ») |
| PREUVE_OUBLI | 4 en français, 5 en arabe | son oublié (« chap » pour « chapeau ») |
| PREUVE_NASALE | 2,5 | même voyelle mais nasale, ou l'inverse (« chant » pour « chat », « ballot » pour « ballon ») |
| PREUVE_AUTRE_NASALE | 6 | voyelle différente et nasale (« cinq » pour « sac ») |
| PREUVE_AJOUT_DEDANS | 1 | son ajouté dans le mot (« choix » pour « chat ») |
| PREUVE_AJOUT_BORD | 2 | son ajouté au début ou à la fin (« achat », « chap » pour « chat ») |
| PREUVE_DOUTE | 2 | entre ce seuil et celui de la faute : pas sûr, on fait répéter |
| SEUIL_CONTEXTE | 0,50 | part minimale des sons du mot reconnus |
| SEUIL_MOT_OUBLIE | 0,60 | part de sons absents pour un mot « sauté » |
| MAX_SONS_EN_TROP | 8 | au-delà : enregistrement trop bruité |
| ECART_MAX_AJOUT | 0,28 s | au-delà, un son en plus n'appartient pas au mot |

**Voyelles que le modèle confond** (attendue → entendue), preuve demandée :
- français : a→e, o→a, o→e, u→o : 5 ;
- arabe : a→e, i→e et u→o toujours acceptées ; i→a et u→a : 4.

### Différences acceptées (jamais des fautes)

- **Oubli** : le « ə » (« ch'val »). En arabe : voyelles, semi-voyelles, hamza, et le « n » d'un mot terminé par un tanwin (ً ٌ ٍ).
- **Remplacement** : ب entendu « p » en arabe ; « un » (œ̃) dit « in » en français.
- **Ajout dans le mot** : un son identique à son voisin (سُكَّر) ; le « ə » ; en arabe, tout sauf une vraie consonne (ni semi-voyelle, ni hamza) ; dans une phrase française, z, t, n avant un mot qui commence par une voyelle (liaison).
- **Avant le mot** : petits mots et hésitations. Français : l, l e, l a, œ, y n, d e, d y, e, m. Arabe : a, e, i, o, u, a l, e l, i l, l, ʔ, ʔ a, ʔ a l, w a. Et le début du mot répété (« cha… chapeau »).
- **Après le mot** : le mot répété (« chat chat »). Français : œ, ə, j, w, ɥ. Arabe : tout sauf une consonne, et aussi « n », la hamza et la dernière consonne répétée (terminaisons كَلْبُ, كَلْبُن).

Les sons avant et après ne comptent que s'ils sont **collés** au mot : écart ≤ 0,28 s entre sons successifs.

### Mot isolé : `analyser_mot(entendus, api, cible, langue, mot)`

1. Aucun son → `incertain`, raison `rien_entendu`.
2. Plus de (sons attendus + 8) sons → `incertain`, raison `bruit`.
3. Moins de 50 % des sons du mot reconnus → `incertain`, raison `mot_non_reconnu`. Fais le calcul avec et sans le son travaillé et garde le meilleur des deux. Une voyelle remplacée par une autre voyelle compte comme reconnue.
4. Pour chaque différence non acceptée, calcule la preuve : au-dessus du seuil → `fautes` ; entre 2 et le seuil → `doutes` ; sinon elle est ignorée.
5. Ajoute les sons en trop collés avant ou après le mot.
6. `statut` (son travaillé) : `erreur` si une faute touche ce son, `incertain` (raison `confiance`) si c'est un doute, sinon `correct`.
7. `mot_reussi` = statut `correct`, aucune faute **et** aucun doute.
8. `entendu` = les sons attendus, avec les fautes et les doutes à leur place. C'est ce qu'on affiche : « Entendu » ne contredit jamais le verdict.
9. `autre_mot` = plus de la moitié des sons sont faux, et plus de la moitié des sons autres que le son travaillé aussi (« coq » dit « tot » reste le mot « coq ») ; ou plus de max(3, longueur du mot) sons ajoutés.

Chaque `Erreur` contient `attendu`, `entendu`, `operation`, `type_erreur`, `conseil_fr`, `conseil_ar`, `langue_seconde` et **`position`** : l'indice du son attendu dans le mot ; pour un ajout, l'indice du son qui le précède (−1 = au début). Garde dans `attendu` le symbole d'origine du lexique (« ɔ̃ » et non « o ») pour afficher « on ».

### Phrase : `analyser_phrase(entendus, mots, cible, langue)`

Aligne toute la phrase, puis répartis les paires mot par mot. Chaque mot est jugé comme un mot isolé (étapes 4 à 9), avec deux statuts de plus :
- ≥ 60 % de sons oubliés → `mot_saute` ;
- son travaillé juste mais au moins 2 autres sons remplacés → `erreur_lecture`.

Les sons en trop avant ne se vérifient que sur le premier mot, et ceux d'après que sur le dernier. `nb_corrects` compte les mots avec `mot_reussi`.

### L'erreur dans le mot (`lettres.py`)

`decouper(mot, api, langue)` coupe le mot en groupes de lettres et dit quels sons chacun écrit : ch·a·p·eau ↔ ʃ a p o. Calcule-le automatiquement par programmation dynamique, pour ne rien ajouter au lexique. Coûts : écriture connue 0 ; lettre muette 0,6 (0 si ce n'est pas une lettre) ; correspondance inconnue 1,5 ; son sans lettre 2.

**Écritures françaises** (plusieurs sons possibles séparés par « / ») :
- voyelles : a à â = a ; e é è ê ë ai aî ei er ez = e ; i ï y = i/j ; î = i ; o ô au eau = o ; ou = u/w ; où oû = u ; u = y/ɥ ; û = y ; eu œu oeu = œ ; oi oî = w a ; oy = w a j ; ay = e j ;
- nasales : on om = ɔ̃ ; an am em = ɑ̃ ; en = ɑ̃/ɛ̃ ; in im yn ym ain ein = ɛ̃ ; un = œ̃/ɛ̃ ; um = œ̃ ; oin = w ɛ̃ ;
- consonnes : b ; c = k/s ; ç sc = s ; ch = ʃ/k ; d ; f ph = f ; g = g/ʒ ; ge j = ʒ ; gn = ɲ ; gu = g ; k ck q qu = k ; l ; ill il = j ; m ; n ; p ; r = ʁ ; s = s/z ; t = t/s ; th = t ; v ; w = w/v ; x = k s/g z/s/z ; z ; consonnes doubles comme la simple, sauf ss = s et ll = l/j.

**Arabe** : une lettre et ses signes forment un groupe (شَ = ʃ a). Voyelle longue : la consonne avec sa voyelle brève écrit la consonne, et ا و ي ى écrivent la voyelle. Tanwin = voyelle + n. ة muette possible. Hamza non écrite dans la prononciation possible.

`montrer(mot, api, fautes, langue, doutes)` retourne des morceaux `(texte, état)` : `juste`, `remplace`, `oublie`, `ajoute`, `incertain`. Une lettre muette reste collée au son d'avant. **En arabe, les lettres doivent rester attachées** : ni marge ni bordure autour d'un morceau, et le liant invisible U+200D de chaque côté d'un « +x » placé au milieu d'un mot.

### Classement et conseils : `classer(attendu, entendu, langue)`

Teste dans cet ordre :

1. **Oubli** — type « oubli du son »
   - FR : Le son « {attendu} » a été oublié. Écoute bien et redis le mot lentement.
   - AR : نَسِيتَ الصَّوْتَ « {attendu} ». اِسْتَمِعْ جَيِّدًا وَأَعِدِ الْكَلِمَةَ بِبُطْءٍ.
2. **Ajout** — type « son ajouté »
   - FR : Un son en trop a été ajouté.
   - AR : أَضَفْتَ صَوْتًا زَائِدًا.
3. **Traits inconnus** — type « substitution »
   - FR : « {attendu} » a été remplacé par « {entendu} ».
   - AR : قُلْتَ « {entendu} » بَدَلَ « {attendu} ».
4. **ʃ → s** — type « ch → s (langue trop en avant) »
   - FR : Arrondis les lèvres comme pour un bisou et recule un peu la langue : chhhh.
   - AR : دَوِّرْ شَفَتَيْكَ كَأَنَّكَ تُرْسِلُ قُبْلَةً، وَأَرْجِعْ لِسَانَكَ قَلِيلًا: شْشْشْ.
5. **s → ʃ** — type « s → ch (langue trop en arrière) »
   - FR : Étire les lèvres en sourire, la langue derrière les dents du haut : sssss.
   - AR : اِبْتَسِمْ، وَضَعْ لِسَانَكَ خَلْفَ أَسْنَانِكَ الْعُلْيَا: سْسْسْ.
6. **ʁ ou r → l** — type « r → l »
   - FR : Le « r » ne se fait pas avec le bout de la langue : la pointe reste en bas.
   - AR : الرَّاءُ: طَرَفُ اللِّسَانِ يَرْتَجِفُ خَلْفَ الْأَسْنَانِ الْعُلْيَا.
7. **r → ʁ** — type « ر → غ »
   - FR : Fais vibrer le bout de la langue derrière les dents du haut, pas le fond de la gorge.
   - AR : اِجْعَلْ طَرَفَ لِسَانِكَ يَهْتَزُّ خَلْفَ أَسْنَانِكَ، لَا فِي الْحَلْقِ.
8. **Même lieu et même mode, attendu voisé** — type « voisement (le son devrait vibrer) »
   - FR : Mets ta main sur ta gorge : elle doit vibrer quand tu fais ce son.
   - AR : ضَعْ يَدَكَ عَلَى حَلْقِكَ: يَجِبُ أَنْ يَهْتَزَّ.
9. **Même lieu et même mode, attendu non voisé** — type « voisement (le son ne devrait pas vibrer) »
   - FR : Ce son se fait sans vibrer : chuchote-le d'abord.
   - AR : هَذَا الصَّوْتُ بِلَا اهْتِزَازٍ: قُلْهُ هَمْسًا أَوَّلًا.
10. **Fricative → occlusive** — type « souffle arrêté (fricative → occlusive) »
    - FR : Ne bloque pas l'air : laisse-le sortir longtemps, comme un serpent.
    - AR : لَا تُوقِفِ الْهَوَاءَ: دَعْهُ يَخْرُجُ طَوِيلًا.
11. **Lieu plus en avant que prévu** — type « antériorisation (son fait trop en avant) »
    - FR : Ce son se fait plus au fond de la bouche : garde la pointe de la langue en bas.
    - AR : هَذَا الصَّوْتُ يَخْرُجُ مِنْ آخِرِ الْفَمِ: أَبْقِ طَرَفَ لِسَانِكَ إِلَى الْأَسْفَلِ.
12. **Lieu plus en arrière que prévu** — type « postériorisation (son fait trop en arrière) »
    - FR : Ce son se fait à l'avant de la bouche, avec le bout de la langue ou les lèvres.
    - AR : هَذَا الصَّوْتُ يَخْرُجُ مِنْ مُقَدِّمَةِ الْفَمِ.
13. **Sinon** — type « substitution »
    - FR : « {attendu} » a été remplacé par « {entendu} ». Écoute le modèle et répète.
    - AR : قُلْتَ « {entendu} » بَدَلَ « {attendu} ». اِسْتَمِعْ وَأَعِدْ.

## 9. Progression, jeu et voix

**Progression (`bkt.py`)**, Bayesian Knowledge Tracing :
- Paramètres : P(L0) = 0,2 ; apprentissage 0,15 ; étourderie 0,1 ; hasard 0,2. Maîtrise à 0,85.
- Réponse juste : p' = p(1−s) / (p(1−s) + (1−p)g). Réponse fausse : p' = p·s / (p·s + (1−p)(1−g)). Puis p = p' + (1−p')·0,15.
- Compétences : `art:{son}:{niveau}` (articulation, commune aux deux langues) et `lec:{langue}:{son}` (lecture, par langue).
- Niveaux : ecoute → son → syllabe → mot → phrase. Le niveau actuel est le premier non maîtrisé.
- Sauvegarde JSON : prénom, maîtrise, historique, paramètres.

**Jeu (`jeu.py`)** : 1 étoile par mot réussi, 1 par mot bien lu dans une phrase. Un même enregistrement ne rapporte qu'une fois (garde les 200 dernières empreintes). Coffres : en bois 5 🪵, de bronze 15 🥉, d'argent 30 🥈, d'or 50 🥇, de diamant 80 💎. Une fonction donne l'avancement de 0 à 1 vers le prochain coffre.

**Voix modèle (`voix.py`)** : edge-tts, français `fr-FR-EloiseNeural`, arabe tunisien `ar-TN-ReemNeural`, vitesse `-20%`. Cache MP3 dans `data/audio_cache/`, nom = 16 premiers caractères du SHA-1 de `voix|vitesse|texte`. Retourne `None` en cas d'échec et supprime le fichier incomplet. Seuls les mots du lexique sont envoyés à ce service, jamais la voix de l'enfant.

## 10. Interface (`app.py`)

Page : titre « Nutq », icône 🗣️, mise en page centrée. Les modèles sont mis en cache avec `st.cache_resource` (message « Chargement du modèle de sons (première fois : téléchargement)… »). Si le modèle français échoue, affiche un avertissement et utilise le modèle multilingue.

### Enregistreur
- `st.audio_input("🎙️ Appuie et parle", sample_rate=48000, key=…)`. Les 16 kHz par défaut coupent les aigus et font ressembler « s » à « ch ». `sample_rate=None` ne fonctionne pas comme annoncé : mets bien 48000.
- **Clé différente pour chaque langue + son + mot (ou phrase)** : sinon l'ancien enregistrement reste et il est noté sur le nouveau mot.
- Voix brute : avec `st.html(..., unsafe_allow_javascript=True)`, placé avant les onglets, remplace une seule fois `navigator.mediaDevices.getUserMedia` pour forcer `echoCancellation`, `noiseSuppression` et `autoGainControl` à `false`.
- Juste après l'enregistrement, affiche un lecteur légendé « 🎧 Ta voix (enregistrement original) » / « 🎧 صَوْتُكَ (التَّسْجِيلُ الْأَصْلِيُّ) » qui joue **le fichier exact**, sans aucun traitement.
- Dessous, un volet fermé « 🔇 Ta voix avec moins de bruit (ce que Nutq analyse) » / « 🔇 صَوْتُكَ بِضَجِيجٍ أَقَلَّ (مَا يُحَلِّلُهُ نُطْق) » joue la version nettoyée, celle qui est vraiment analysée.

### Barre latérale
- Titre « 🗣️ Nutq » ; champ « Prénom (pseudonyme) », défaut `enfant_demo` ; choix « Langue » : Français / العربية ; liste « Son travaillé » au format `ch  /ʃ/`.
- « Niveau actuel pour /ʃ/ : **mot** ».
- Compteur « ⭐ N étoiles » avec barre « Prochain : 🪵 Coffre en bois (5 ⭐) », ou « Tous les coffres sont ouverts ! 🎉 ». Remplis cette zone **à la fin** du script pour qu'elle soit à jour.
- « Données stockées uniquement sur cet ordinateur. »

### Onglet « Mot »
1. Si le lexique contient une vidéo : volet « 👀 Regarde comment on fait » / « 👀 شَاهِدْ كَيْفَ نَقُولُهَا », avec la source.
2. Liste des mots, puis le mot en 48 px (droite à gauche en arabe).
3. Bouton « 🔊 Écoute le modèle » / « 🔊 اِسْتَمِعْ إِلَى النَّمُوذَجِ », lecture automatique. En cas d'échec : « Voix indisponible (vérifiez internet et la bibliothèque edge-tts). »
4. Enregistreur, lecteur de la voix, puis analyse.

**Pas de voix** (ou aucun son reconnu) : message bleu, sans note, sans étoile, sans progression :
- FR : Je n'ai pas entendu ta voix. Approche-toi du micro, appuie et parle.
- AR : لَمْ أَسْمَعْ صَوْتَكَ. اِقْتَرِبْ مِنَ الْمِيكْرُوفُونِ، اِضْغَطْ وَتَكَلَّمْ.

**Sinon**, affiche « Entendu : /ʃ a/ — attendu : /ʃ a/ » avec le champ `entendu` du résultat. Si les sons bruts du modèle sont différents, ajoute « — brut, avant vérification : /…/ ». Puis :

| Cas | Affichage FR | Affichage AR |
|---|---|---|
| Mot réussi (vert) | Bravo ! Tout le mot est bien dit. | أَحْسَنْتَ! قُلْتَ الْكَلِمَةَ كُلَّهَا جَيِّدًا. |
| Une ou plusieurs fautes (orange) | Presque ! Regarde où est l'erreur, puis redis tout le mot. | اِقْتَرَبْتَ! اُنْظُرْ أَيْنَ الْخَطَأُ، ثُمَّ أَعِدِ الْكَلِمَةَ كُلَّهَا. |
| `autre_mot` (orange) | Ce n'est pas encore le bon mot. Écoute le modèle, puis redis-le. | لَيْسَتْ هَذِهِ هِيَ الْكَلِمَةَ. اِسْتَمِعْ إِلَى النَّمُوذَجِ ثُمَّ أَعِدْ. |
| Doute (bleu) | Je ne suis pas sûr d'avoir bien entendu « p ». Redis le mot, s'il te plaît. | لَسْتُ مُتَأَكِّدًا مِنْ « … ». أَعِدِ الْكَلِمَةَ مِنْ فَضْلِكَ. |
| Incertain : bruit (bleu) | Il y a trop de bruit autour de toi : rapproche-toi du micro et dis seulement le mot. | هُنَاكَ ضَجِيجٌ كَثِيرٌ: اِقْتَرِبْ مِنَ الْمِيكْرُوفُونِ وَقُلِ الْكَلِمَةَ فَقَطْ. |
| Incertain : mot non reconnu (bleu) | Je n'ai pas reconnu le mot. Écoute-le et redis-le tranquillement. | لَمْ أَتَعَرَّفْ عَلَى الْكَلِمَةِ. اِسْتَمِعْ وَأَعِدْهَا بِهُدُوءٍ. |
| Incertain : autre (bleu) | Je n'ai pas bien entendu, tu peux répéter ? | لَمْ أَسْمَعْ جَيِّدًا، أَعِدْ مِنْ فَضْلِكَ. |

**Le mot en 48 px avec l'erreur à sa place**, pour un mot réussi, fautif ou douteux. Chaque état a une couleur **et** un soulignement différent, pour les enfants qui distinguent mal les couleurs :

| État | Style |
|---|---|
| juste | vert `#1b8a3a` |
| remplacé | orange `#d97706`, fond orange à 15 %, trait plein de 4 px |
| oublié | rouge `#c0262d`, fond rouge à 12 %, pointillé de 4 px |
| ajouté | violet `#8b5cf6`, petit « +p » en exposant, fond violet à 15 % |
| pas sûr | gris `#7a7a7a`, tirets de 3 px |

**Sous le mot, une phrase par faute** (sans répéter deux fois la même) :

| Faute | FR | AR |
|---|---|---|
| remplacé | À la place de « p », j'ai entendu « t ». | سَمِعْتُ « … » بَدَلَ « … ». |
| oublié | Tu as oublié « eau ». | نَسِيتَ « … ». |
| ajouté au début | Tu as ajouté « a » au début. | أَضَفْتَ « … » فِي الْأَوَّلِ. |
| ajouté dans le mot | Tu as ajouté « ou » dans le mot. | أَضَفْتَ « … » دَاخِلَ الْكَلِمَةِ. |
| ajouté à la fin | Tu as ajouté « p » à la fin. | أَضَفْتَ « … » فِي الْآخِرِ. |

Ensuite **un seul conseil** : « 💡 » + le conseil de la section 8, pour le son travaillé d'abord, sinon pour la première faute. Pas de conseil pour un oubli, un ajout, une « substitution » simple ou un autre mot : le message dit déjà tout. Dessous, en petit : « Pour l'orthophoniste : {type d'erreur} ».

En français, cite les lettres du mot lui-même (« eau »). Sinon, écris les sons en lettres courantes :
- **FR** : ʃ ch ; tʃ tch ; ʒ j ; ʁ r ; ɲ gn ; j ill ; w ou ; u ou ; y u ; ɥ u ; ø œ eu ; ɔ o ; ɛ è ; e é ; ə e ; ɔ̃ on ; ɑ̃ an ; ɛ̃ in ; œ̃ un.
- **AR** : ʃ ش ; s س ; k ك ; r ر ; l ل ; t ت ; b ب ; m م ; n ن ; d د ; f ف ; q ق ; ʒ ج ; z ز ; ħ ح ; ʕ ع ; h ه ; x خ ; ʁ غ ; ʔ ء ; sˤ ص ; tˤ ط ; dˤ ض ; θ ث ; ð ذ ; w و ; j ي ; a ـَ ; i ـِ ; u ـُ ; aː ا ; iː ي ; uː و.

**Après l'analyse :**
- Mot réussi → 1 étoile (notification « +1 ⭐ »), et mémorise le niveau de voix dans la session. Le **niveau habituel** de l'enfant est la médiane de ces niveaux.
- Coffre ouvert → ballons et « 🪵 Tu as ouvert le **Coffre en bois** ! ».
- Statut `correct` ou `erreur`, une seule fois par enregistrement : mets à jour `art:{son}:mot` (son travaillé juste ?). Mets à jour `lec:{langue}:{son}` (mot entier réussi ?) seulement s'il y a une faute ou un mot réussi : un doute ne compte pas.

### Onglet « Phrase »
Même déroulé, texte en 36 px. Chaque mot est affiché avec ses erreurs à leur place (mêmes styles) ; un mot sauté est entièrement en style « oublié ». Affiche dans l'ordre :
1. « 4/5 mots bien lus ».
2. S'il y a un doute : « En gris : pas sûr d'avoir bien entendu. » / « بِالرَّمَادِيِّ: لَسْتُ مُتَأَكِّدًا مِمَّا سَمِعْتُ. ».
3. Une ligne par problème : « **chat** : Tu as ajouté « p » à la fin. » ; « mot sauté » / « كَلِمَةٌ مَنْسِيَّةٌ » ; « mot mal lu (lecture) » / « كَلِمَةٌ لَمْ تُقْرَأْ جَيِّدًا ».
4. « Entendu : /l ə · ʃ a p · …/ », un mot entre chaque point.

L'enfant gagne autant d'étoiles que de mots bien lus.

### Onglet « Mon trésor »
« ⭐ N étoiles », puis les 5 coffres en colonnes (icône 48 px, grisée à 35 % si fermée, « ✅ ouvert » ou « 15 ⭐ »). En bas : « Chaque bonne réponse rapporte une étoile. On ne perd jamais d'étoile. »

### Onglet « Collecte de tests » (pour l'équipe)
Choix du texte (mots et phrases du son), type correct / erreur, « Son prononcé à la place (ex. s, ch, t, l, p, d, gh, y, oubli) » si erreur, prénom (défaut `equipe`), enregistreur et bouton « 💾 Enregistrer ce fichier ». Enregistre `{langue}_{nom du son}_{texte}_{type}_{prénom}_{n}.wav` (caractères spéciaux remplacés par `_`) dans `data/recordings/` et ajoute une ligne à `manifest.csv` : `fichier,langue,son,texte,type,son_imite`.

## 11. Règles à respecter dès le départ

La première version avait ces défauts, corrigés depuis. Ne les réintroduis pas :
1. Pour l'empreinte d'un enregistrement, utilise **SHA-1 du contenu**, pas `hash()` de Python, qui change à chaque démarrage.
2. Nettoie le prénom (lettres, chiffres, `_`, `-`) avant d'en faire un nom de fichier.
3. N'affiche jamais d'alphabet phonétique dans un message destiné à l'enfant : seulement des lettres courantes. La ligne « Entendu / attendu » est pour l'adulte.
4. Les mots comme « postériorisation » sont pour l'orthophoniste : en petit, sous le conseil.
5. Ne donne jamais « Bravo » parce que le son travaillé est bon : vérifie tout le mot.

## 12. Scripts

- **`installer.bat`** : trouve Python 3.12 (ou l'installe avec `winget install -e --id Python.Python.3.12 --scope user`), crée `.venv`, installe `requirements.txt`, lance les tests, écrit tout dans `installer_log.txt`.
- **`lancer.bat`** : ouvre `http://localhost:8501` après 8 secondes et lance `.venv\Scripts\python.exe -m streamlit run app.py --server.headless true`.
- **`scripts/test_faisabilite.py`** : lit `manifest.csv`, analyse chaque fichier et affiche par langue les lectures correctes reconnues, les fausses alertes, les erreurs détectées et le bon diagnostic du son produit. Accepte les alias (ch, sh, gh, y, j, r et lettres arabes). Écrit `resultats.csv`. Verdict « ✅ faisable » si **≥ 70 %** des erreurs sont détectées et **≤ 20 %** de fausses alertes. Compte un mot comme réussi avec `mot_reussi`, pas seulement avec le statut du son travaillé.

## 13. Tests et critères d'acceptation

Écris `tests/test_moteur.py`, qui simule les sons entendus sans charger de modèle audio :

| Mot attendu | Sons entendus | Résultat |
|---|---|---|
| chat (ʃ) | ʃ a | réussi |
| chat (ʃ) | s a | erreur « ch → s » |
| chat (ʃ) | a | erreur, oubli |
| chat (ʃ) | s (certitude 0,4) a | incertain, aucune faute |
| chat (ʃ) | ʃ (certitude 0,4) a | réussi |
| chat (ʃ) | ʃ w a | « ch » juste, « w » ajouté, non réussi |
| chat (ʃ) | ʃ w (certitude 0,3) a | même résultat |
| chat (ʃ) | ʃ w (certitude 0,1) a | réussi, et `entendu` = ʃ a |
| chat (ʃ) | ʃ ɑ̃ | « ɑ̃ » au lieu de « a » (« chant ») |
| chat (ʃ) | ʃ a p, « p » collé au mot | « p » ajouté, position 1 |
| chat (ʃ) | a ʃ a, « a » collé au mot | « a » ajouté, position −1 (« achat ») |
| chat (ʃ) | l ə ʃ a | réussi (« le chat ») |
| chat (ʃ) | ʃ a, puis « p » 1 s après | réussi |
| chat (ʃ) | ʃ a ʃ a | réussi (mot répété) |
| chapeau (ʃ) | ʃ a p | « o » manquant |
| chapeau (ʃ) | ʃ a t o | « t » au lieu de « p » |
| chapeau (ʃ) | ʃ a t (certitude 0,4) o | aucune faute, un doute, non réussi |
| chapeau (ʃ) | ʃ a p i | « i » au lieu de « o » |
| chapeau (ʃ) | ʃ a p u | « u » au lieu de « o » |
| chapeau (ʃ) | ʃ u t o | deux fautes : a → u, p → t |
| chapeau (ʃ) | ʃ a t | deux fautes : p → t, « o » manquant |
| chapeau (ʃ) | ʃ ɛ p o | aucune faute (voyelle proche) |
| chapeau (ʃ) | ʃ a l p o | « l » ajouté |
| chapeau (ʃ) | m a t i | `autre_mot` |
| cheval (ʃ) | ʃ v a l | réussi |
| ballon (b) | b a l o | « o » au lieu de « ɔ̃ » |
| coq (k) | k ɔ t | erreur, position 2 |
| coq (k) | t ɔ t | erreur, deux fautes, pas `autre_mot` |
| café (k) | t a f e | erreur, antériorisation |
| rat (ʁ) | r a | réussi |
| bol (b) | p ɔ l | erreur, voisement |
| رُمَّان (r) | ʁ a m aː n | erreur « ر → غ » |
| جَمَل (l) | ʒ a m a l | réussi |
| كَلْب (k) | k a l | non réussi |
| كَلْب (k) | k a l p | réussi |
| كَلْب (k) | k a l d b | « d » ajouté, position 2 |
| سُكَّر (s) | s u k k a r | réussi |
| سَمِيرٌ (s) | s a m iː r | réussi |

Teste aussi : le découpage en lettres de **tous** les mots du lexique (chaque son a ses lettres) ; l'erreur placée dans le mot (chapeau dit « château » → cha **p** eau ; شَمْس dit « سَمْس » → **شَ** مْس) ; le liant U+200D en arabe ; la preuve sur une petite matrice de probabilités ; le décodage « ɑ » puis tilde → « ɑ̃ » ; la réduction de bruit (bruit seul plus faible de 5 à 9 dB, volume de la voix inchangé à 0,5 dB près, même durée) ; la phrase « Le chat cherche la vache » avec un mot sauté et avec « chap » ; la progression ; les étoiles (pas de double récompense) et les coffres ; la détection de voix (bruit seul refusé, silence refusé, voix acceptée, voix 20 dB plus faible que d'habitude refusée).

**Dans l'application lancée, vérifie que :**
1. Un enregistrement sans parole, avec le bruit de la pièce, ne donne aucune note.
2. « 🎧 Ta voix » joue un WAV à 48 kHz identique à l'enregistrement reçu, et le volet « 🔇 » la même durée avec moins de bruit.
3. Changer de mot, de son ou de langue vide l'enregistreur.
4. Réafficher la page ne redonne pas d'étoile pour le même enregistrement.
5. « chap », « choix », « chant », « achat » pour « chat », et « château », « chap » pour « chapeau » ne donnent jamais « Bravo », et l'erreur est affichée au bon endroit dans le mot.
6. Tout fonctionne en français et en arabe (lettres arabes toujours attachées), sans erreur dans la console.

Le micro ne marche que sur `http://localhost` ou en HTTPS : indique-le dans le README, avec le conseil d'utiliser un micro proche de la bouche et une pièce calme.

## 14. Limites à écrire dans le README

- Les seuils ont été réglés sur des voix de synthèse. Ils doivent être recalibrés avec de vraies voix grâce à l'onglet « Collecte de tests ».
- Le modèle arabe est nettement moins précis que le modèle français : plus de mots justes sont signalés à tort.
- La réduction de bruit baisse un bruit régulier (ventilateur, souffle), pas les voix des autres : une personne qui parle près du micro peut être prise pour l'enfant.
- Dans un endroit bruyant, les erreurs d'analyse augmentent. Utilise un micro proche de la bouche.
- En arabe, les voyelles brèves oubliées ou ajoutées ne sont pas signalées.
- Le prototype couvre 6 sons par langue. Les emphatiques arabes (ص ض ط ظ) et le zozotement ne sont pas traités.
