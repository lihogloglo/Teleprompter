package dev.metzook.teleprompter.vault

/**
 * The first-run demo script, in English and French. Each one is two things at
 * once (idea from https://github.com/lelanddutcher/open-prompter
 * `OpenPrompter/Resources/demo-everything.md`, MIT; our own
 * text): read aloud, it teaches the app (follow voice, improvising, the
 * page-back phrase, touch to re-sync); parsed, it exercises every markdown and
 * stage-direction rule of SPEC §4.2. `DemoScriptsTest` pins the spoken token
 * stream of both, so any parser change shows up there.
 */
object DemoScripts {

    /** The demo for a language tag ("fr", "fr-FR"); English for anything else. */
    fun forLanguage(lang: String?): String =
        if (lang?.lowercase()?.startsWith("fr") == true) FR else EN

    /** File name the demo is saved under in the local script folder. */
    fun fileName(lang: String?): String =
        if (lang?.lowercase()?.startsWith("fr") == true) "Bienvenue.md" else "Welcome.md"

    val EN = """
---
lang: en
---

# Welcome

This script teaches the app while you read it out loud. Anything dimmed is a stage direction: it stays on the glass for you, and the prompter never waits for you to say it. [Smile, you are on camera]

## Follow voice

Tap the screen to pause, then tap the Follow voice chip. If the speech model for your language is not on the phone yet, that tap downloads it. The first time you turn it on, the app asks for the microphone. Everything runs on the phone. (pause)

Now read at your own pace. The text moves when you speak and waits when you stop. Slow down or speed up, and the text keeps pace.

## Improvise

Now go off script for a moment and tell the camera what you had for breakfast.

[Improvise a sentence or two]

The scroll holds still while you talk. When you come back to these words, it finds you and carries on.

## Go back

Stumbled on a line? Ask for the page back. Try it once now. [Say "Go back, go back"] The page jumps back one screen, and tracking picks up from the eyeline. Read on from there, and when you get back here, carry on past the cue.

## Touch to re-sync

If the prompter ever loses you, put a finger on the text and drag the line you are reading onto the eyeline. When you let go, it follows you from that line.

## How scripts are written

Your scripts are plain Markdown files, so you can write them in Obsidian or any notes app. Headings like the one above mark sections: you see them, but you never say them. **Bold**, *italic* and ==highlighted== words are read as usual, and a link like [[Recording tips|this one]] or [the guide](https://example.com) shows only its words.

Stage directions come in a few shapes. Square brackets [look at the lens] and Obsidian comments %%a private note%% are dimmed. So are short cues in parentheses (laughs) and camera directions in capitals, PUSH IN like this one. A parenthesis you actually say (and that's the point) stays in the text, and so does an acronym, like the NASA team.

CUT TO: CLOSE-UP

(beat)

Lists show their bullets, but you only say the words:

- Write the script in Markdown
- Read it at your own pace
  - pause whenever you like
- Ask for the page back if you stumble

1. Open a script
2. Tap to start
3. Read

- [x] Download a speech model
- [ ] Record your first take

> A quote is read like any other paragraph.

> [!tip] Callouts
> The title is a label, not a line. The body is read as usual,
> - and so are its bullet points.

Footnotes stay off the glass[^1]: the marker disappears, and so does the note.

[^1]: This footnote definition is never shown.

Tables, code blocks and images are dropped, so nothing appears between this line and the next one.

| Shot | Length |
| --- | --- |
| Wide | 5 seconds |

```
print("not shown")
```

![[diagram.png]]

---

That's everything. Open your own script, and break a leg.

## Sources

This section is dropped: the prompter leaves out a trailing Sources, References or Notes section, where research notes usually go.
""".trim()

    val FR = """
---
lang: fr
---

# Bienvenue

Ce texte vous apprend à utiliser l'application pendant que vous le lisez à voix haute. Tout ce qui est grisé est une indication de jeu : elle reste à l'écran pour vous, et le prompteur n'attend jamais que vous la disiez. [Souriez, vous êtes à l'image]

## Suivi de la voix

Touchez l'écran pour faire une pause, puis touchez la puce Follow voice. Si le modèle de reconnaissance de votre langue n'est pas encore sur le téléphone, ce geste le télécharge. La première fois que vous l'activez, l'application demande l'accès au micro. Tout reste sur le téléphone. (pause)

Lisez maintenant à votre rythme. Le texte avance quand vous parlez et attend quand vous vous taisez. Ralentissez ou accélérez, il s'adapte.

## Improviser

Sortez du texte un instant et racontez à la caméra ce que vous avez mangé ce matin.

[Improvisez une phrase ou deux]

Le défilement reste immobile pendant que vous parlez. Quand vous revenez à ces mots, il vous retrouve et repart.

## Revenir en arrière

Vous avez buté sur une phrase ? Demandez la page précédente. Essayez une fois maintenant. [Dites « Retour retour »] La page remonte d'un écran, et le suivi reprend à la ligne de lecture. Relisez à partir de là, et quand vous revenez ici, continuez après l'indication.

## Toucher pour resynchroniser

Si le prompteur vous perd, posez un doigt sur le texte et faites glisser la ligne que vous lisez jusqu'à la ligne de lecture. Quand vous lâchez, il vous suit à partir de cette ligne.

## Comment écrire vos textes

Vos textes sont de simples fichiers Markdown : écrivez-les dans Obsidian ou dans n'importe quelle application de notes. Les titres comme celui du dessus marquent les sections : vous les voyez, mais vous ne les dites jamais. Les mots en **gras**, en *italique* ou ==surlignés== se lisent normalement, et un lien comme [[Conseils de tournage|celui-ci]] ou [le guide](https://example.com) n'affiche que ses mots.

Les indications de jeu prennent plusieurs formes. Les crochets [regardez l'objectif] et les commentaires Obsidian %%une note privée%% sont grisés. Tout comme les courtes indications entre parenthèses (rire) et les indications de caméra en capitales, PLAN LARGE comme celle-ci. Une parenthèse que vous dites vraiment (et c'est tout l'intérêt) reste dans le texte, tout comme un sigle, comme l'équipe de la SNCF.

COUPE : GROS PLAN

(silence)

Les listes affichent leurs puces, mais vous ne dites que les mots :

- Écrivez le texte en Markdown
- Lisez-le à votre rythme
  - faites des pauses quand vous voulez
- Demandez la page précédente si vous butez

1. Ouvrez un texte
2. Touchez pour démarrer
3. Lisez

- [x] Télécharger un modèle de reconnaissance
- [ ] Enregistrer une première prise

> Une citation se lit comme n'importe quel paragraphe.

> [!note]
> Le titre d'un encadré est une étiquette, pas une phrase. Son contenu se lit normalement,
> - tout comme ses puces.

Les notes de bas de page restent hors de l'écran[^1] : l'appel disparaît, et la note aussi.

[^1]: Cette définition de note n'est jamais affichée.

Les tableaux, les blocs de code et les images sont retirés : rien n'apparaît entre cette ligne et la suivante.

| Plan | Durée |
| --- | --- |
| Large | 5 secondes |

```
print("pas affiché")
```

![[schema.png]]

---

C'est tout. Ouvrez votre propre texte, et bonne prise !

## Références

Cette section est retirée : le prompteur laisse de côté une section finale Sources, Références ou Notes, là où va d'habitude la recherche.
""".trim()
}
