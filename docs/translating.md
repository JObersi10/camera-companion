# Translating

The app is in English. A translation needs no programming.

1. Copy [strings.xml](../app/src/main/res/values/strings.xml) to a new folder next to `values`, named after your
   language: `values-de` for German, `values-fr` for French, `values-pt-rBR` for Brazilian Portuguese.
2. Translate the text between the tags. Leave the names in `name="…"` alone.
3. Keep `%1$s`, `%1$d` and `%d` in the text. The app puts a name or number there. You may move them.
4. For `<plurals>`, add the forms that your language has: `one`, `few`, `many`, `other`.
5. Open a pull request. The app offers your language by itself, also in Android's own language settings.

Short is good: many texts stand on buttons. If something does not fit or cannot be translated well, say so in the
pull request, and the English text can change too.

Values such as "ƒ/2.8", "ISO 400" and the names of camera modes come from the camera and stay as they are.
