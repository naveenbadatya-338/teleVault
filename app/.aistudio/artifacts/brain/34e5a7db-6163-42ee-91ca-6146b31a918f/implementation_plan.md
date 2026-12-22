# TeleVault — Telegram Cloud Gallery & File Drive

TeleVault is a native Android cloud gallery and personal file drive built with Kotlin and Jetpack Compose (Material 3) that stores photos, videos, and documents in private Telegram channels via TDLib. It combines a Google Photos–style date-grouped media timeline with a Google Drive–style folder browser, keeping Telegram API credentials securely persisted on-device using Android Keystore–backed encryption until the user explicitly signs out.

## User Review & Critical Decisions

> [!IMPORTANT]
> The plan reflects every choice confirmed during clarification alongside all original requirements. Please review the architecture and flows below before approving execution.

- **Confirmed App Name**: **TeleVault** (9 characters, Play Policy compliant, synchronized across launcher label, project title, and platform metadata).
- **Confirmed Visual Direction**: **Dynamic Material 3 with Telegram Blue** — supports Android 12+ dynamic color when enabled, anchored by a crisp Telegram Blue palette (`#229ED9` / `#0088CC`) with clean light and dark modes, subtle tonal elevation, and generous 8 dp rhythm.
- **Confirmed Photos Storage Model**: **Single private Photos Vault channel** — all photos and videos uploaded from the Photos tab or the global upload button default to a dedicated private channel created and managed automatically by TeleVault (`TeleVault Photos`), preserving original quality and EXIF data when uploaded as Documents.
- **Confirmed Drive File Actions**: **Download, share, rename, and delete** — full item action sheets inside every Drive folder backed by real TDLib operations and local Room metadata sync.
- **Zero-Permission Media & Document Picking**: Uses Android Photo Picker (`PickVisualMedia` / `PickMultipleVisualMedia`) and Storage Access Framework (`OpenDocument`) so no broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`) are ever requested.

---

## 1. Overview & Core Concept

- **What It Does**: Lets any Telegram user turn their own private Telegram channels into a fast, organized, original-quality cloud photo gallery and file drive. The app connects directly to Telegram's servers via TDLib on the device—no third-party relay server is involved.
- **Target Audience / Persona**: Privacy-conscious Android users and mobile photographers who want unlimited, uncompressed personal photo/video backups and lightweight folder-based file storage using their own Telegram account and API keys.
- **Key Value**: Full ownership of credentials and files, original-quality uploads as Telegram Documents (preserving EXIF metadata and avoiding compression), instant offline-resilient browsing via local Room metadata and thumbnail caching, and seamless multi-step sign-in that persists securely across restarts.

---

## 2. User Experience & Visual Design

### Key User Flows

1. **First-Launch API Key Setup & Telegram Sign-In**
   - On startup, TeleVault checks Android Keystore–backed encrypted storage for saved `api_id`, `api_hash`, and session readiness.
   - If missing or signed out, the user sees an onboarding flow featuring custom hero artwork, a concise step-by-step helper card, and a button that opens `https://my.telegram.org` in a Chrome Custom Tab (with browser fallback) so they can copy their credentials.
   - Guided multi-step authorization follows TDLib's real state machine:
     1. **API Credentials**: Numeric `API ID` input and masked `API Hash` input (with show/hide toggle and inline validation).
     2. **Phone Number**: International phone number entry with helpful formatting hint.
     3. **Verification Code**: OTP code entry sent by Telegram.
     4. **2FA Password (Optional)**: Masked password input shown automatically only when TDLib returns `AuthorizationStateWaitPassword`, complete with password hint display if available.
   - Once authorized, `api_id`, `api_hash`, and active session state are saved securely in encrypted storage. Subsequent launches initialize TDLib automatically and jump straight to the main workspace.

2. **Photos Tab (Google Photos Style)**
   - Chronological, date-grouped timeline grid (`Today`, `Yesterday`, `December 2026`, etc.) displaying all photos and videos stored in the private `TeleVault Photos` vault channel.
   - Pinch-friendly 3-column adaptive grid (expanding on tablets/foldables) with video duration badges, original-document indicator chips, and progressive thumbnail loading via Coil backed by local TDLib cache paths.
   - Tapping an item opens a full-screen immersive viewer with swipe navigation, pinch-to-zoom for images, integrated video playback (ExoPlayer / Media3), EXIF/file metadata sheet, download to device, share via Android `FileProvider`, and delete action.
   - Empty state displays custom friendly artwork and a direct prompt to upload the first photo or video.

3. **Drive Tab (Google Drive Style)**
   - Folder list / grid browser where each folder corresponds to a private Telegram channel created and managed by TeleVault (identified by a structured description tag and stored in Room).
   - Supports creating new folders (creates a private Telegram channel), browsing contents inside a folder, pull-to-refresh syncing from TDLib, and a per-file action sheet with:
     - **Download**: Downloads the file from Telegram into the app's cache and/or saves via `CreateDocument` SAF picker, showing live progress.
     - **Share**: Shares the downloaded file via system share sheet using `FileProvider`.
     - **Rename**: Updates the displayed filename locally and updates the Telegram message caption / metadata tag for cross-session consistency.
     - **Delete**: Confirms via dialog, deletes the message from the private Telegram channel, and removes the cached Room entry.
   - Includes a subtle search/filter bar to quickly locate folders or files by name or MIME type.

4. **Floating Upload Button & Progress Queue Bar**
   - Persistent Material 3 FAB (`+`) on Photos and Drive tabs opens a clean modal bottom sheet offering: **Pick Photos & Videos** (Photo Picker) and **Pick Documents** (`OpenDocument`).
   - Photos & videos picked from the Photos tab (or via the quick photo option) route into the private `TeleVault Photos` vault channel; documents picked while inside a Drive folder upload into that specific folder channel (or prompt to pick/create a folder if at Drive root).
   - Respects the user's **"Upload as Original Document"** setting—sending as uncompressed `InputMessageDocument` when enabled (default ON) to preserve original resolution and EXIF metadata, or as compressed media when toggled OFF.
   - A docked, animated **Upload Queue Progress Bar** sits above the bottom navigation bar showing active upload count, file name, percentage progress, retry/cancel actions, and completion confirmation.

5. **Account Tab**
   - Profile header displaying the signed-in Telegram user's avatar, full name, `@username`, and phone number retrieved live from TDLib.
   - Storage & cache summary card showing indexed photo count, folder count, and local thumbnail cache size.
   - Settings section with:
     - **Upload as Original Document** switch (persisted locally, defaults to ON).
     - **Clear Thumbnail Cache** action with confirmation feedback showing freed space.
     - **Open API Portal** quick reference link (read-only masked API ID display for transparency).
   - Prominent **Sign Out** button styled clearly in error/destructive tones: opens a confirmation dialog explaining that credentials and local cache will be wiped, calls TDLib `logOut`, clears Keystore-encrypted `api_id` and `api_hash`, wipes Room metadata and local TDLib session/cache files, and routes cleanly back to the initial API Key setup screen.

### Visual Identity & Theme

- **Aesthetic Direction**: Calm, precision-crafted cloud utility blending Google Photos' airy media clarity with Telegram's crisp blue identity—clean surfaces, generous whitespace, rounded tonal cards, and zero clutter.
- **Color Palette & Mood** (Material 3 `ColorScheme` tokens + dynamic color on Android 12+):
  - *Primary*: Telegram Blue (`#0088CC` light / `#4DB6F2` dark) with crisp white / deep navy `onPrimary`.
  - *Secondary*: Cool Slate Cyan (`#4A6572` light / `#9BB8C7` dark) for metadata pills and folder accents.
  - *Tertiary*: Soft Teal Mint (`#00897B` light / `#4DB6AC` dark) for completed uploads and verified vault badges.
  - *Background & Surfaces*: Crisp neutral daylight (`#F8FAFC` / `#FFFFFF` / `#EEF3F7`) in light mode; deep slate obsidian (`#0D1419` / `#151F26` / `#1C2933`) in dark mode—avoiding harsh pure black or muddy grays.
  - *Error*: Material crimson (`#BA1A1A` light / `#FFB4AB` dark) reserved for destructive Sign Out / Delete confirmations and failed uploads.
- **Typography & Hierarchy**: Locally bundled Google Font pairing via `font-util` — **Plus Jakarta Sans** for clean geometric display titles, date headers, and navigation labels, paired with **Inter** for legible body text, file names, sizes, and numeric progress indicators (`tabular-nums` alignment).
- **Adaptive Layout & Accessibility**:
  - Full edge-to-edge rendering (`enableEdgeToEdge()`) with proper `WindowInsets` handling across status bars, camera cutouts, and gesture navigation bars.
  - Bottom `NavigationBar` with 3 tabs (`Photos`, `Drive`, `Account`) on Compact screens; automatically switches to a `NavigationRail` on Medium/Expanded screens (tablets/foldables).
  - Minimum `48.dp` interactive touch targets on all buttons, icons, chips, and sheet actions, descriptive `contentDescription` labels, and `testTag` identifiers on primary interactive controls.
- **Interactive Feedback & Motion**: Smooth spring transitions across onboarding steps, animated progress bars in the upload queue, crossfade transitions on full-screen viewer open/close, subtle shimmer placeholders while TDLib resolves remote thumbnails, and Material 3 snackbars for completions and recoverable errors.

---

## 3. Key Product Decisions & Trade-Offs

- **TDLib Prebuilt Library (`io.github.tdlib-android:core` & `ktx`)**
  - *Chosen Approach*: Use Maven Central `0.1.6` prebuilt AARs wrapped in a dedicated singleton `TdLibManager` exposing coroutine `suspend` calls and `Flow` state streams.
  - *Why*: Eliminates heavy NDK C++ compilation while giving native-speed Telegram MTProto encryption, chunked large-file uploads, resumable downloads, and real-time updates directly from Telegram servers.
  - *Trade-Off*: APK size increases due to multi-ABI native `.so` binaries; mitigated by clean dependency hygiene and commenting out unused template libraries.

- **Android Keystore–Backed Encrypted Credential Storage**
  - *Chosen Approach*: Encrypt `api_id`, `api_hash`, and session flags using a hardware-backed AES-256-GCM `SecretKey` generated in `AndroidKeyStore`, persisted as base64 ciphertext + IV inside a private preferences file (avoiding deprecated `EncryptedSharedPreferences` alpha APIs while keeping zero extra external security dependencies).
  - *Why*: Meets strict security best practices, survives app restarts cleanly, never embeds API keys in source/BuildConfig, and allows instant cryptographic wipe on Sign Out.

- **Local Metadata & Thumbnail Caching via Room**
  - *Chosen Approach*: Use Room with KSP and reactive `Flow<List<...>>` DAOs as a local index mirroring the Telegram private vault/folder channels, message IDs, file IDs, captions/display names, MIME types, timestamps, sizes, and cached local thumbnail paths.
  - *Why*: Instant app startup and smooth scrolling without waiting on repeated TDLib history round-trips, plus clean cache cleanup and complete wipe on Sign Out.
  - *Note*: Telegram channels remain the single source of truth for durable user files; Room serves strictly as the fast local index and thumbnail cache.

- **Media3 ExoPlayer for Video Playback & FileProvider for Sharing**
  - *Chosen Approach*: Embed `androidx.media3:media3-exoplayer` + `media3-ui` for reliable playback of downloaded/cached MP4/MOV/MKV videos inside the full-screen previewer, and configure an AndroidX `FileProvider` for safe `content://` sharing without exposing `file://` URIs.
  - *Why*: Handles Android video codecs, seek controls, and modern Play-compliant sharing smoothly.

- **Folder Mapping Convention in Telegram**
  - *Chosen Approach*: Each Drive folder is a private Telegram channel tagged with a subtle marker in its description (e.g., `televault:folder`), and the Photos vault is tagged `televault:photos_vault`. On launch after sign-in, TeleVault discovers existing tagged channels automatically so folders and photos re-sync smoothly even on a fresh install.
  - *Why*: Keeps storage self-describing inside Telegram without needing any external cloud database.

---

## 4. Technical Architecture & Data Strategy

### Architecture & Component Diagram

```text
┌──────────────────────────────────────────────────────────────────────┐
│                         Jetpack Compose UI                           │
│  ┌──────────────────┐  ┌──────────────────┐  ┌────────────────────┐  │
│  │  OnboardingFlow  │  │   MainScaffold   │  │ FullScreenViewer   │  │
│  │  • API ID/Hash   │  │  • Photos Tab    │  │ • Pinch-Zoom Image │  │
│  │  • Phone Input   │  │  • Drive Tab     │  │ • Media3 Video     │  │
│  │  • OTP Code      │  │  • Account Tab   │  │ • Info/Share/Del   │  │
│  │  • Optional 2FA  │  │  • Upload Queue  │  │                    │  │
│  └────────┬─────────┘  └────────┬─────────┘  └─────────┬──────────┘  │
└───────────┼─────────────────────┼──────────────────────┼─────────────┘
            │                     │                      │
            ▼                     ▼                      ▼
┌──────────────────────────────────────────────────────────────────────┐
│                    ViewModels (StateFlow / MVVM)                     │
│   AuthViewModel  │  PhotosViewModel  │  DriveViewModel  │ AccountVM  │
└───────────┬─────────────────────┬──────────────────────┬─────────────┘
            │                     │                      │
            ▼                     ▼                      ▼
┌──────────────────────────────────────────────────────────────────────┐
│                       Repository & Services Layer                    │
│  ┌──────────────────┐  ┌──────────────────┐  ┌────────────────────┐  │
│  │ AuthRepository   │  │ VaultRepository  │  │  UploadQueueMgr    │  │
│  │ • Session state  │  │ • Channel sync   │  │  • Sequential queue│  │
│  │ • Sign out wipe  │  │ • Rename/Delete  │  │  • Progress Flow   │  │
│  └────────┬─────────┘  └────────┬─────────┘  └─────────┬──────────┘  │
└───────────┼─────────────────────┼──────────────────────┼─────────────┘
            │                     │                      │
     ┌──────┴────────┐     ┌──────┴───────┐       ┌──────┴──────┐
     ▼               ▼     ▼              ▼       ▼             ▼
┌──────────┐   ┌────────────────┐   ┌──────────────────┐   ┌──────────┐
│ Keystore │   │  TdLibManager  │   │  Room Database   │   │  Coil &  │
│ Crypto   │   │ (tdlib-android │   │  (Local Cache)   │   │  Media3  │
│ Store    │   │   core + ktx)  │   │  • DriveFolders  │   │  Engine  │
│ api_id   │   │ • Updates Flow │   │  • MediaItems    │   │          │
│ api_hash │   │ • Send suspend │   │  • UploadTasks   │   │          │
└──────────┘   └────────────────┘   └──────────────────┘   └──────────┘
```

### Data Model & State

- **Encrypted Credential Store**: Stores AES-256-GCM encrypted `api_id`, `api_hash`, `is_authenticated`, `photos_vault_chat_id`, and user preference `upload_as_original_document` (default `true`).
- **Room Local Cache Entities**:
  - `DriveFolderEntity`: `chatId` (PK), `title`, `description`, `isPhotosVault`, `itemCount`, `lastSyncedAt`, `createdAt`.
  - `MediaItemEntity`: `id` (PK composite `chatId_messageId`), `chatId`, `messageId`, `telegramFileId`, `remoteUniqueId`, `displayName`, `mimeType`, `fileSizeBytes`, `dateAddedEpochSec`, `isVideo`, `durationSec`, `width`, `height`, `isOriginalDocument`, `localThumbnailPath`, `localFilePath`, `uploadState`.
- **Upload Queue State**: In-memory + Room-backed queue items tracking `id`, `sourceUri`, `displayName`, `mimeType`, `targetChatId`, `bytesUploaded`, `totalBytes`, `status` (`QUEUED`, `UPLOADING`, `COMPLETED`, `FAILED`), and `errorMessage`.
- **Authorization State Machine**: Sealed UI state mirrored cleanly from TDLib `UpdateAuthorizationState` (`CheckingSession`, `NeedsApiCredentials`, `WaitingPhoneNumber`, `WaitingCode`, `WaitingPassword(hint)`, `Ready`, `LoggingOut`, `Error`).

### Interactive Component & State Mapping

- **API Setup Screen**: Validates numeric `api_id` and non-empty hex `api_hash`; opens `https://my.telegram.org` via Chrome Custom Tabs; persists credentials encrypted on success before calling `setTdlibParameters`.
- **Phone / OTP / 2FA Steps**: Submit directly to `SetAuthenticationPhoneNumber`, `CheckAuthenticationCode`, and `CheckAuthenticationPassword`; display exact TDLib error messages inline with retry support and a back/reset option if the user mistypes their phone number or API keys.
- **Photos Timeline**: Observes `Flow<List<MediaItemEntity>>` for the `TeleVault Photos` channel grouped by formatted date section headers; triggers background TDLib `getChatHistory` sync and on-demand `downloadFile` for missing thumbnails; updates UI reactively via Room.
- **Drive Browser**: Lists non-vault `DriveFolderEntity` rows; **Create Folder** opens a dialog that calls TDLib `createNewSupergroupChat(isChannel = true)` with tag `televault:folder` and inserts into Room; inside a folder, file rows support **Download** (with live progress), **Share** (`FileProvider` intent), **Rename** (updates caption/metadata + Room), and **Delete** (confirm dialog + `deleteMessages` + Room removal).
- **Upload FAB & Queue**: Copies picked content URI safely to a temporary staging file in `cacheDir` (since TDLib requires a filesystem path), enqueues into `UploadQueueManager`, sends via `SendMessage` (`InputMessageDocument` when *Upload as Original Document* is ON, or `InputMessagePhoto` / `InputMessageVideo` otherwise), tracks `UpdateFile` upload byte progress to drive the progress bar, and deletes the temporary staged copy once complete.
- **Account & Sign Out**: Loads current Telegram user (`getMe`) and profile photo; toggles `uploadAsOriginalDocument`; computes and clears local thumbnail cache directory (`clearThumbCache`); on **Sign Out** confirmation, calls TDLib `logOut`, cancels active transfers, deletes Room rows, removes TDLib database/files directories, wipes Keystore-encrypted credentials, and navigates back to `NeedsApiCredentials`.

### Key Dependencies & Manifest Configuration

- **Libraries Added / Enabled**:
  - `io.github.tdlib-android:core:0.1.6` & `io.github.tdlib-android:ktx:0.1.6`
  - `io.coil-kt:coil-compose` (already in Version Catalog)
  - `androidx.navigation:navigation-compose` (already in Version Catalog)
  - `androidx.room:room-runtime`, `room-ktx`, `room-compiler` via KSP (already configured)
  - `androidx.browser:browser` (for Chrome Custom Tabs opening `https://my.telegram.org`)
  - `androidx.media3:media3-exoplayer` & `androidx.media3:media3-ui` (for video playback in full-screen viewer)
  - `org.jetbrains.kotlinx:kotlinx-serialization-json` (for type-safe navigation routes)
- **Permissions & Manifest**:
  - Only `android.permission.INTERNET` and `android.permission.ACCESS_NETWORK_STATE` (normal install-time permissions). Zero broad storage permissions.
  - `androidx.core.content.FileProvider` configured for sharing downloaded files from cache/downloads.
  - Custom adaptive launcher icon designed and generated for **TeleVault**.
  - Custom visual assets generated for onboarding hero art and empty vault/drive states.

> [!NOTE]
> Unused pre-existing template dependencies (such as Firebase/Retrofit/Moshi blocks) will be commented out where safe so APK size and build speed stay lean while leaving project configuration clean.
