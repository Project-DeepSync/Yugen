# Community emoji

Submit original PNG files through the Community emoji GitHub issue form. Submissions are public. Yugen does not download from issues.

Maintainers review the artwork, rights, name and file size. Approve by merging the reviewed PNG into `android/app/src/main/assets/emoji/` on main. The picker lists PNG files in that directory via the GitHub API. The bundled index.json supplies the initial offline pack.

For direct publication use Emoji → Community → Admin. The connected GitHub account must have push access and either repository administrator access or a Community admin role. GitHub branch rules still apply. Publish creates a single new PNG and never replaces one. The picker accepts the first 250 eligible files. The name is visible in GitHub history. Use unique names matching `[a-z0-9_]{2,32}`. Keep each PNG square, at most 512 pixels per side and 128 KiB. Use a new name for a new image. Never reuse an old name for unrelated art.

The app downloads approved images from this repository and keeps them on the device. Messages contain relative Markdown references such as `![:yugen:](emoji/yugen.png)`. Only approved names resolve to images. The standard Twemoji picker sends Unicode characters.
