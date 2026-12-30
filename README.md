**English** · [Français](docs/fr.md)

<img src="docs/logo/florilege.svg" width="96" alt="">

# Florilège

An Android app to sort the photos of an [Immich](https://immich.app) server without effort. It finds the photos that look alike,
picks the best one of each set, and you confirm with one button. The others go to the trash.

<p>
  <img src="docs/captures/home-en.webp" width="24%" alt="Home: 640 photos sorted, 3 sets ready, and June over the years">
  <img src="docs/captures/series-en.webp" width="24%" alt="Suggested choice: one photo kept per set">
  <img src="docs/captures/viewer-en.webp" width="24%" alt="Full screen: one button to keep the photo or send it to the trash">
  <img src="docs/captures/scene-en.webp" width="24%" alt="What do you keep: the photos side by side with their marks">
</p>

- **Whose photos?** Yours only, on your own Immich server. Photos shared by a partner are neither counted nor offered.
- **Where do they go?** Nowhere: they are compared on the phone, by measures and small face models, without any LLM. No account other
  than Immich, no cloud, no Google service, no usage statistics.
- **Can I undo?** Yes, as long as the trash is not emptied. Immich keeps it for 30 days by default, **then the photos are deleted**.
- **What is never offered?** Favorites, photos rated, edited or with a caption, stacks, and the pages of a document.

> **Make a backup first**, as before any tool that changes a photo library. The trash is **on from the start**. To only try, sign in,
> then turn off Options > “Put the photos I don’t keep in the Immich trash” **before your first OK**: your photos in
> Immich stay as they are.

Florilège is an independent project, **not affiliated with Immich** nor approved by its team. It is young: tested on few phones and
libraries.

## Install

You need **Android 12** or later, and **Immich 4** or later with a password, an SSO (OAuth) or an API key.

1. On the phone, open the [latest release](https://github.com/LM1LC3N7/immich-florilege/releases/latest) and download the file ending
   in `.apk`.
2. Open it. Android asks to allow your browser to install apps: allow it, then go back and install.
3. Open Florilège, type the address of your Immich, then sign in. The app shows only the ways that your Immich accepts: email and
   password, or your usual sign-in page (SSO). An API key works too.

The address uses `https` unless you write `http://` in front, which is accepted only at home (`http://192.168.1.20`): a password never
travels in clear over the Internet. Port 2283 is tried too.

**With [Obtainium](https://github.com/ImranR98/Obtainium)**, if you already use it to follow your apps, tap on the phone:

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/LM1LC3N7/immich-florilege"><img src="docs/obtainium.png" height="48" alt="Get it on Obtainium"></a>

The link goes through the site of Obtainium, which has ads and counts visits. To avoid it, paste
`https://github.com/LM1LC3N7/immich-florilege` in Obtainium > “Add app”. Then turn off the automatic search in Florilège: one is enough.

**SSO.** Your usual sign-in page opens in the browser: the app never sees the password, and passkeys work. If the Immich app already
signs in this way, there is nothing to set up: the return address is the same, `app.immich:///oauth-callback`. The browser must know
“Auth Tab” (Chrome 137 or later, and those built on it); otherwise, use an API key. Closing an account in the SSO does not remove the key
of the app: delete it in Immich too.

**Updates.** The app looks for a new version on GitHub when it opens and offers “Update”. To look right now: Options > “Look for a new
version”. Android asks for a permission the first time. The automatic search can be turned off in the options.

## Use

The app shows 10 sets with a choice already made. “OK for these 10 sets” confirms them all; “Undo the last OK” takes them back, one OK
after another. To change a set, tap it. You can keep several photos, or none.

A photo found twice comes among these sets as “The same photo, in several versions”, even when one of them was sorted long ago: the best
quality stays, and takes the place of the other one in its albums.

- **What to sort?** Everything, a year, a summer, two dates, or an album.
- **“June, over the years”**: on the home screen, three photos of this month, from different years. Tap one to enlarge it. “See in Immich”
  opens it in the Immich app or, without it, on your server in the browser. “Don’t show this photo again” puts a painful memory aside:
  nothing changes in Immich.
- **Clean up**: old screenshots, receipts, photos entirely blurred or black, pictures received by message with a few words on them (jokes,
  wishes). Tap the ones to keep. With the smart search and the text recognition of Immich turned on, also the photos taken as a reminder:
  price tags, screens, car parks, whiteboards.
- **Videos**: copies made by a messaging app (the better one stays), those that look alike, very short ones, old screen recordings, those
  received by message, and the largest ones, where most of the space is. The triangle plays a video before you decide.
  Copies are shown with the one that stays: length, dimensions, size and albums of each.
- **Month by month**: all the photos of a month, a page at a time. Everything stays, unless you touch it.
- **Today’s challenge**: one small thing to do, different each day. Nothing is lost if you skip it.
- **Your figures** (photos sorted, space saved, trophies) come back by themselves if you install the app again, or sort on a second
  phone with the same account.
- **With the family**: the figures of the others are on the home screen; tap the big number for all the scores and your trophies. The app
  joins by itself a shared Immich album where someone already shows a score, or whose name contains “Florilège”. It tells you, and “Take my
  figures back” removes them: it does not join again. For any other shared album, you choose it yourself.
- **Trash**: the last 30 photos removed, to take back one by one. Older ones are in the trash of Immich.
- **How the app chooses**: what counts, and how much. In an open set, “Show the app’s choice” gives the marks of each photo.
- Options > **Results**: what you corrected. “Send the results” shares choices and figures, never photos.

## What changes in Immich

With the trash on, after each OK:

- the photos not kept go to the Immich trash. Nothing leaves if that trash is turned off in Immich, or if the photo to keep is gone;
- the photos kept get the tag **“Florilège”**, so that they are not offered again, even after a new installation. Deleting this tag
  starts everything again. The photo file does not change;
- the photo kept takes the place of the removed one in its albums. If an album does not take it, both stay;
- **your figures**, and only sums, are written in the *metadata* of the three oldest photos sorted: Immich has no place for the data of an
  app, and does not show these anywhere. Someone who sees one of these photos in a shared album could read them with a tool.

**With the family**, one comment for each person in the shared album, which all those who see the album can read:
`🌸 Florilège · 📷 312 · 💾 1.2 GB · 🔥 40` (photos sorted, space saved, photos of the last 7 days). Nothing else is written there.

**External libraries.** When its trash is emptied, Immich also deletes the original file of an external library, unless the folder is
[mounted read-only](https://docs.immich.app/features/libraries) (`:ro`).

**Access.** Your password is used once and never stored. The app creates its own API key, visible in Immich under the name
“Florilège - …”; deleting it there cuts the access. Immich has no permission limited to the trash: this key could also delete for good.
The app never asks for that (`Trash.kt`, checked by the tests). It also has a permission to change photo details, the narrowest one that
Immich has to keep your figures, used for nothing else (`FigureNotes.kt`). For a key without that permission, choose “Use an API key” when signing
in and turn the trash off there.

**Copies on the phone.** The app can also put them in the trash of Android, only when Immich has the very same file, byte for byte, in
its own trash.

## Without Immich (experimental)

“I don’t have an Immich server”, under the address, sorts the photos of the phone, without a server. **These may be the only copy**: Android empties its trash after
30 days, and the photos are then lost. This mode has only been tried on an emulator. Make a backup and start with a small folder. Faces,
closed eyes and receipts are not recognized there. You can move to Immich later without sorting again.

## Privacy and security

- No Play Services, Firebase, ML Kit nor tracking library. The CI checks each APK (`scripts/ci/check-privacy.sh`).
- The search for updates tells GitHub nothing but what any website receives (IP address).
- The Immich key is encrypted by the phone. No photo is written on it.
- Each permission is explained on a screen before Android asks:

| Permission | When |
|---|---|
| See the photos and their location | Without Immich, or for the copies on the phone |
| Manage photos without confirming | Same cases; optional |
| Local network (Android 17) | When Immich is at home |
| Install apps | For its own updates |
| Notifications | To show the work done while the phone charges, and when the first sets are ready; optional |

**Check an APK.** `apksigner`, from the Android build tools, must show this SHA-256 for the certificate:

```bash
apksigner verify --print-certs florilege-X.Y.Z.apk
# 97eb8bd5aa157455f20acb2b36b5e33da6324381d6182d8fc177464a6d948fe6
```

Report a security issue in private: see [SECURITY.md](SECURITY.md). For anything else, open an
[issue](https://github.com/LM1LC3N7/immich-florilege/issues), in English or French.

## Made with an AI, and with safeguards

**An AI writes the code of Florilège** (Claude Code, by Anthropic), from the first line. I would rather say it plainly: here is how the
project is run, so that you can judge for yourself.

**What I do, as the person in charge.** I decide what the app does and what it must never do. I try the versions on my own phone and my own
photos, and send back what goes wrong. The AI merges and publishes with my general agreement, once every check has passed. A risky new
feature first goes out as a pre-release, which no phone is offered.

**What the AI does.** It writes the code, the tests and the documents, and says what it could not check. It never has the key that
signs the app, nor access to my Immich: it only sees what I choose to send it.

**What limits mistakes**

| Risk | Safeguard |
|---|---|
| Losing a photo | Only ever to the trash, never a direct delete. Each photo is looked at again just before, and the tests cut the work at every step |
| A bug | More than 400 automatic tests, a rule that a fixed bug gets a test which fails without the fix, warnings treated as errors, and trials on a real Immich server set up for that |
| A dependency that is too many, or tampered with | Only the usual building blocks of Android (AndroidX, by Google) and Kotlin (JetBrains); each file downloaded is checked against a known fingerprint, and a new version waits 7 days |
| A leak | No tracking, no Google service, checked in each APK. The code and its history are searched for forgotten secrets |
| A fake update | The app only installs an APK signed with the same key, and published versions cannot be modified |
| Something forgotten | [Written rules](CLAUDE.md), [decisions and their reasons](docs/reprise.md), and [what is not done or not tested yet](TODO.md), all public |

**What this does not guarantee.** An AI is wrong sometimes, and so are tests. No outside expert has reviewed this code. That is why the
trash can be undone, and why a backup comes first.

**In the app, there is no generative AI**: measures and two small face models that run on the phone. Your photos are never sent to an AI
service.

## On an iPhone or a computer (trial)

A web page shows the same screens, made from the same files. Installed beside your Immich, it uses the trash as the app does. On
GitHub Pages, where you type the address of your Immich, it only shows what would be kept. **It was never tried on a real iPhone.** How to
install it, and what to know first: [docs/web.md](docs/web.md) (in French).

## Development

Java 21 and the Android SDK. The other documents are in French.

```bash
./gradlew spotlessApply                # format (ktlint)
./gradlew test verifyRoborazziDebug    # engine, screens and their look, without a phone
./gradlew lintRelease assembleRelease  # Android Lint and unsigned APK
./gradlew assembleDev                  # test version, installed beside the real one, signed with a public key
./gradlew -p web pages                 # web version (also needs Rust)
```

Start with [CLAUDE.md](CLAUDE.md) (rules of the project) and [docs/reprise.md](docs/reprise.md) (where things stand), then
[the engine](docs/moteur.md), [tests](docs/tests.md), [releases](docs/release.md), [ergonomics](docs/ergonomie.md),
[mockups](docs/maquettes/README.md), [the trial of a web version](docs/web.md) and [what is left to do](TODO.md).

## License

GPL-3.0, see [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
