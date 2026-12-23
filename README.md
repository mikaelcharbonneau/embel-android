# Embel for Android

A native Android app (Kotlin and Jetpack Compose) for phones, foldables and tablets. The web app and
the backend live in [mikaelcharbonneau/embel](https://github.com/mikaelcharbonneau/embel); the iPhone
and iPad app lives in [mikaelcharbonneau/embel-ios](https://github.com/mikaelcharbonneau/embel-ios).
This app does what the iPhone app does, the same way, and nothing in the backend was changed for it.

## What it does (matching the iPhone app of December 8, 2026)

- **Sign in** with Google (when it is switched on in Supabase), or with the email and password of an
  existing Embel account. The session is kept and refreshed by Supabase's Kotlin library.
- **Home**: describe your idea in the prompt box (or pick one of the web app's examples). Sending it
  saves the brand and starts competitor research right away, as the web app's Home does. Pictures
  from your Library can be attached.
- **Projects**: the brands of your current workspace, newest first, with search, pull to refresh,
  "Show more projects" and New brand.
- **Brand conversation**: the brand's conversation with Embel, the open question's options right
  above the reply box (one tap for a single choice; tick, then Send for several), typed replies and
  questions, Library pictures attached to a reply, and "The brand so far".
- **AI model**: Home's prompt box and the reply box offer the AI models the server lists
  (`GET /api/models`): Embel's default, then Anthropic's Claude models, with what each costs when it
  is more than a step's usual credits. The choice is remembered on the device and holds for every
  brand. The menu is hidden while Embel's default is the only model.
- **Library**: every file Embel made for your brands, in the web app's two views, grouped by brand
  and by the journey's sections, with filters and search. Open a file to see it at full size and
  save or share it. Every file is checked against its recorded hash before it is shown or shared.
- **Styles**: the workspace's custom styles as a gallery (open, rename, duplicate, delete), and
  **Create a custom style**: a free-form moodboard of pictures from Unsplash stock, the Library or the
  device, a note on each picture or the whole board, then Build style (the same example rules as the
  web app for now), editable MUST / SHOULD / NEVER rules, a palette, the style prompt and Preview.
  It saves to the workspace as you work, so a style made here shows on the website and on iPhone.
- **Settings**: Account (name, time zone, date format, sign out, download my data, delete account),
  Workspace (switch or create workspaces, rename, plan and credits, members, invitations by email or
  link, transfer ownership, delete) and Usage. Invitations may be refused from the app while the
  server's bot check only knows browsers; the app then says to use the website.
- **Menu** (phones) or **sidebar** (tablets and open foldables): workspace (opens Settings to switch
  it), credits left this month, recent projects, Settings, Sign out and Delete account.

Layouts follow Android's window sizes:

| Window | Example | Layout |
|---|---|---|
| Compact, under 600 dp wide | A phone; a foldable when folded | Bottom tabs (Home, Projects, Library, Styles) and a Menu page with Settings, as on the regular iPhone |
| Medium, 600 to 840 dp | A tablet in portrait; an open foldable held upright | An icon rail; the full sidebar opens over the page; "The brand so far" opens from a bar button |
| Expanded, 840 dp and wider | A tablet in landscape; an open foldable held sideways | The website's sidebar, which narrows to icons while a brand is open, with "The brand so far" beside the conversation, as on iPad |

Opening or closing a foldable switches layout and keeps the brand that is open.

Not here yet (also missing on iPhone; see the web app for these): the Name step and everything
after it, creating an account, password reset, and renaming or deleting projects.

## Plans and Google Play Billing

The credits (Menu, sidebar) and Settings → Workspace → See plans open **Plans**: Free, Pro and Studio
as on the website, bought through Google Play Billing at the website's prices (Pro $7.99, Studio
$27.99 a month). The code is `data/Purchases.kt` and `ui/plans/PlansScreen.kt`.

- Products: subscriptions `embel_pro` and `embel_studio`, each with one auto-renewing base plan
  `monthly`. The purchase carries the workspace's id as its obfuscated account id.
- Each purchase goes to the web app, `POST /api/billing/google/purchases` with `X-Embel-Workspace` and
  `{ productId, purchaseToken }`, which checks it with Google and answers the workspace's billing. The
  app acknowledges the purchase only after that answer, so Google refunds a purchase Embel never
  confirms (after 3 days), and one that couldn't reach Embel is sent again at the next launch.
- Only the workspace's owner buys. A workspace that pays on the website (Stripe) or through Apple
  changes its plan there. Moving up (Pro to Studio) starts at once; moving down starts at the renewal.
- **The server side is not built yet**: until it is, a purchase answers 404 and Google refunds it.
  Buying also needs the app created in Play Console with those two subscriptions, and a build from
  Play (internal testing) with a license tester account.

## How it reaches Embel

Exactly as the iPhone app (`docs/iphone-app-access.md` in the web app's repository):

- Reads (current workspace, brands, credits) go to Supabase directly with the signed-in person's own
  login, so the database's row security decides what they can see.
- Anything that writes or starts AI work calls the web app's API routes with
  `Authorization: Bearer <Supabase access token>` and `X-Embel-Account: <user id>`.
- Google sign-in returns through `embel://auth-callback`, the same address as the iPhone app, which
  is already on the Supabase project's list of allowed redirect addresses.

Apple App Attest protects the iPhone app's AI requests once the server's `EMBEL_APP_ATTEST` is set to
`enforce`. Android has no App Attest; the equivalent is Google Play Integrity, which the server does not
check yet. **While `EMBEL_APP_ATTEST` is `off` or `report`, this app works; set to `enforce`, its AI
requests would be refused** until the server learns Play Integrity.

## Build and run

You need **Android Studio** (it brings the Android SDK, a JDK and the emulator).

1. Open this folder in Android Studio and let it sync (the first sync downloads the build tools).
2. Tell the app where Embel's Supabase project is: copy `embel.example.properties` to
   `embel.properties` at the top of the repository and fill in:
   - `SUPABASE_HOST`: the project address without `https://`, for example `abcdefghijklmnop.supabase.co`.
   - `SUPABASE_PUBLISHABLE_KEY`: the publishable key (`sb_publishable_…`), the web app's
     `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY`. The same two values as the iPhone app's `Config/Local.xcconfig`.
   - `EMBEL_WEB_HOST` (optional): the web app to call, `www.embel.xyz` by default.

   `embel.properties` is ignored by git. Never put a secret or service-role key in it: everything in an
   app can be read by whoever installs it.
3. Pick an emulator (for example Pixel 10, Pixel 10 Pro Fold or Pixel Tablet) and press **Run**.

If you skip step 2 the app still builds and opens, and says "Embel is not connected yet".

From a terminal, with the Android SDK installed:

```sh
./gradlew :app:assembleDebug        # build
./gradlew :app:testDebugUnitTest    # unit tests
./gradlew :app:installDebug         # install on the running emulator
```

## Code map

| Folder | What is there |
|---|---|
| `data/` | Configuration, the Supabase session and reads (`EmbelBackend`), the web app's API (`EmbelWebApi`), the conversation and Library records, attachments |
| `ui/theme/` | Embel's tokens (colours, spacing, 6 and 8 dp corners, text roles), the same values as the web app's `tokens.css` |
| `ui/components/` | Buttons, fields, the prompt box, grouped rows, empty states |
| `ui/shell/` | The layouts for each window size, the sidebar, the Menu page |
| `ui/home`, `ui/projects`, `ui/conversation`, `ui/library`, `ui/account`, `ui/signin` | The screens |
