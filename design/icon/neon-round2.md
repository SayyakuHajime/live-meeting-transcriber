### CONCEPT 1: Furigana Crown
IDEA: Crowns the geometric kanji `文` (language and text) with three floating furigana ruby dots, the rightmost pulsing live red as readings arrive in real time.
COLOUR:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <circle cx="37" cy="29" r="3.8" fill="#FCA5A5"/>
  <circle cx="54" cy="29" r="3.8" fill="#FCA5A5"/>
  <circle cx="71" cy="29" r="3.8" fill="#EF4444"/>
  <rect x="50.5" y="39" width="7" height="10" rx="3.5" fill="#F3F4F6"/>
  <rect x="26" y="46" width="56" height="7" rx="3.5" fill="#F3F4F6"/>
  <path d="M 67 50 Q 60 69 29 82" fill="none" stroke="#F3F4F6" stroke-width="7" stroke-linecap="round"/>
  <path d="M 41 50 Q 48 69 79 82" fill="none" stroke="#F3F4F6" stroke-width="7" stroke-linecap="round"/>
</svg>
```
MONO:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <circle cx="37" cy="29" r="4" fill="#FFFFFF"/>
  <circle cx="54" cy="29" r="4" fill="#FFFFFF"/>
  <circle cx="71" cy="29" r="4" fill="#FFFFFF"/>
  <rect x="50.4" y="39" width="7.2" height="10" rx="3.6" fill="#FFFFFF"/>
  <rect x="26" y="46" width="56" height="7.2" rx="3.6" fill="#FFFFFF"/>
  <path d="M 67 50 Q 60 69 29 82" fill="none" stroke="#FFFFFF" stroke-width="7.2" stroke-linecap="round"/>
  <path d="M 41 50 Q 48 69 79 82" fill="none" stroke="#FFFFFF" stroke-width="7.2" stroke-linecap="round"/>
</svg>
```

### CONCEPT 2: Wave-to-Caret
IDEA: A continuous spoken wave on the left flattens smoothly into a finalized caption baseline and word pill on the right, ending at a tall live-red typing cursor.
COLOUR:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 25 56 C 26 42, 29 32, 34 32 C 40 32, 40 76, 46 76 C 53 76, 53 56, 59 56" fill="none" stroke="#9CA3AF" stroke-width="6" stroke-linecap="round"/>
  <line x1="59" y1="56" x2="70" y2="56" stroke="#F3F4F6" stroke-width="6" stroke-linecap="round"/>
  <rect x="57" y="40" width="15" height="6.5" rx="3.25" fill="#F3F4F6"/>
  <rect x="78" y="34" width="6.5" height="38" rx="3.25" fill="#EF4444"/>
</svg>
```
MONO:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 25 56 C 26 42, 29 32, 34 32 C 40 32, 40 76, 46 76 C 53 76, 53 56, 59 56 L 70 56" fill="none" stroke="#FFFFFF" stroke-width="6.5" stroke-linecap="round"/>
  <rect x="57" y="40" width="15" height="6.5" rx="3.25" fill="#FFFFFF"/>
  <rect x="78" y="34" width="6.5" height="38" rx="3.25" fill="#FFFFFF"/>
</svg>
```

### CONCEPT 3: The Locking Word
IDEA: Captures the exact moment a live word finalizes across a glowing red caret, shifting from a hollow muted interim outline on the right into solid bright ink on the left.
COLOUR:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect x="24" y="27" width="44" height="14" rx="4.5" fill="#F3F4F6"/>
  <rect x="24" y="55" width="21" height="18" rx="4.5" fill="#F3F4F6"/>
  <rect x="50.75" y="48" width="6.5" height="33" rx="3.25" fill="#EF4444"/>
  <rect x="65.5" y="57.5" width="16" height="13" rx="3" fill="none" stroke="#9CA3AF" stroke-width="5"/>
</svg>
```
MONO:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <rect x="24" y="27" width="44" height="14" rx="4.5" fill="#FFFFFF"/>
  <rect x="24" y="55" width="21" height="18" rx="4.5" fill="#FFFFFF"/>
  <rect x="50.75" y="48" width="6.5" height="33" rx="3.25" fill="#FFFFFF"/>
  <rect x="65.5" y="57.5" width="16" height="13" rx="3" fill="none" stroke="#FFFFFF" stroke-width="5"/>
</svg>
```

### CONCEPT 4: Acoustic A
IDEA: Turns the shared vowel `A`—common to Indonesian, English, and Japanese romaji—into a live-transcription monogram by replacing its straight crossbar with a flowing live-red voice wave.
COLOUR:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 26 82 L 54 26 L 82 82" fill="none" stroke="#F3F4F6" stroke-width="8" stroke-linecap="round" stroke-linejoin="round"/>
  <path d="M 25 71 C 35 58, 45 58, 54 68 C 63 78, 73 78, 83 65" fill="none" stroke="#EF4444" stroke-width="7" stroke-linecap="round"/>
</svg>
```
MONO:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 26 82 L 54 26 L 82 82" fill="none" stroke="#FFFFFF" stroke-width="8" stroke-linecap="round" stroke-linejoin="round"/>
  <path d="M 25 71 C 35 58, 45 58, 54 68 C 63 78, 73 78, 83 65" fill="none" stroke="#FFFFFF" stroke-width="7" stroke-linecap="round"/>
</svg>
```

### CONCEPT 5: Voice-to-Caption Brackets
IDEA: Frames a furigana-annotated live word and active red dot between a curved acoustic arc on the left (voice entering) and a square subtitle bracket on the right (structured caption locked in).
COLOUR:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 37 28 C 23 41, 23 67, 37 80" fill="none" stroke="#F3F4F6" stroke-width="7" stroke-linecap="round"/>
  <path d="M 71 28 L 81 28 L 81 80 L 71 80" fill="none" stroke="#F3F4F6" stroke-width="7" stroke-linecap="round" stroke-linejoin="round"/>
  <rect x="39" y="42" width="16" height="5.5" rx="2.75" fill="#FCA5A5"/>
  <rect x="37" y="56" width="20" height="8.5" rx="4.25" fill="#F3F4F6"/>
  <circle cx="66.5" cy="60.25" r="4.25" fill="#EF4444"/>
</svg>
```
MONO:
```svg
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">
  <path d="M 37 28 C 23 41, 23 67, 37 80" fill="none" stroke="#FFFFFF" stroke-width="7.5" stroke-linecap="round"/>
  <path d="M 71 28 L 81 28 L 81 80 L 71 80" fill="none" stroke="#FFFFFF" stroke-width="7.5" stroke-linecap="round" stroke-linejoin="round"/>
  <rect x="39" y="41.5" width="16" height="6" rx="3" fill="#FFFFFF"/>
  <rect x="37" y="56" width="20" height="9" rx="4.5" fill="#FFFFFF"/>
  <circle cx="66.5" cy="60.5" r="4.5" fill="#FFFFFF"/>
</svg>
```

### MY PICK
**CONCEPT 1: Furigana Crown** — Unlike generic equalizer bars over lines that could belong to any audio recorder or podcast player, crowning the unmistakable `文` character with live-red-tipped furigana dots owns the exact typographic signature of your app and stays razor-sharp down to a 24 px status-bar glyph.
