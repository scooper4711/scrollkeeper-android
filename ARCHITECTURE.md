# Architecture

How Scrollkeeper for Android is put together, read from the code at commit 33fc199.

## In short

Scrollkeeper lists the PDFs a person has bought from Paizo, sorts them, and downloads them to the device. It is a port of the [Apple app](https://github.com/scooper4711/scrollkeeper), so the rules for sorting and their names match that app's. The rules, the requests to Paizo and the saving are plain Kotlin without Android. One object, `LibraryStore`, holds what the screens show. Downloads run in a job of Android's, so they go on with the screen off.

## Components

The app and what is outside it. **An arrow means "asks".**

```mermaid
flowchart LR
    app["Scrollkeeper"]
    paizo["Paizo"]
    job["Android's job service"]
    others["PDF viewer, other apps"]
    files["App's own files"]

    app -->|"list, details, downloads"| paizo
    app -->|"keep downloading"| job
    app -->|"open or share a book"| others
    app --> files
```

Another app gets only the one book the user hands it. Unlike on Apple's devices, no Tableside Toolkit app reads the library from here. What the Android apps do share is in the kit's [COOPERATION.md](https://github.com/scooper4711/tabletop-kit/blob/main/COOPERATION.md#the-android-apps).

Inside, the app is four layers. **An arrow means "is built on".**

```mermaid
flowchart TB
    draws["What draws: app"]
    screens["What a screen shows: screens"]
    device["What Android does: device"]
    library["The library: library, titles"]
    kit["Shared kit"]

    draws --> screens
    draws --> device
    screens --> library
    device --> library
    library --> kit
```

## Dependency graph

Each Gradle module and the modules it names. **An arrow means "depends on".** Test dependencies are left out.

The app's own modules:

```mermaid
flowchart TB
    app --> screens
    app --> device
    screens --> library
    device --> library
    library --> titles
```

The kit's modules, which come from [tabletop-kit-android](https://github.com/scooper4711/tabletop-kit-android):

```mermaid
flowchart TB
    app --> about["kit-about-compose"]
    app --> accountsAndroid["kit-accounts-android"]
    library --> http["kit-http"]
    library --> accounts["kit-accounts"]
    library --> filesKit["kit-files"]
    accountsAndroid --> accounts
    accounts --> filesKit
```

To make the graph again, run this in the repository's root, and again in `kit/`:

```sh
grep -E '^ *(api|implementation)\(project' */build.gradle.kts
```

## Subsystems

The names are the Apple app's, but for Device, which that app doesn't need. **An arrow means "uses".**

```mermaid
flowchart TB
    screens["Screens"]
    device["Device"]
    library["Library"]
    demo["Demo"]
    stores["Stores"]
    storage["Storage"]
    titles["Titles"]

    screens --> library
    device --> library
    library <--> demo
    library --> stores
    library --> storage
    stores --> titles
    storage --> titles
```

| Subsystem | Responsible for | Not for | Module |
| --- | --- | --- | --- |
| Titles | What a title is; grouping, sorting, searching | Network, files | `titles`; `library`: `query` |
| Stores | Signing in, listing, download links, product details, covers | Deciding when to ask | `library`: `paizo` |
| Storage | The JSON files; where a book belongs, unpacking an archive | Deciding what to save | `library`: `stored`, `books` |
| Library | What is shown; the account, syncs, downloads, tags, choices | How Paizo answers, how a title is sorted | `library`: `store`, `downloads`, `checks` |
| Demo | An invented library, answered inside the app | Anything real | `library`: `demo` |
| Device | What only Android can do: the download job and its notification, fetching a file, the network's state, free space | Which file is next | `device` |
| Screens | What each screen shows, drawing it, handing a book to another app | Any decision about the library | `screens`, `app` |

| Subsystem | Owns | Called by | Runs |
| --- | --- | --- | --- |
| Titles | Nothing | All the others | Anywhere: values only |
| Stores | Paizo's session, in memory; the covers | Library | The session in a lane of its own; covers off the main thread |
| Storage | The saved files and the books | Library | Off the main thread; the JSON files behind one lock |
| Library | The library in memory, one sync, the list of downloads | Screens, Device | The store's lane; the downloads beside it |
| Demo | A folder of its own, deleted afterward | Library | As the real library |
| Device | Nothing that lasts | Library, Android | Off the main thread |
| Screens | Where the user is, the search, what is being typed | Android | Worked out in the background, drawn on the main thread |

**A lane** is one thread's worth of work at a time, never Android's main thread. Work that waits for Paizo lets the others go on meanwhile.

**In two places the code goes back up**, and the diagram leaves them out: Stores asks Library which titles are built in (`BuiltInTitles`), and Storage saves a type of Library's (`UpdateCheckLog`).

### Library

`LibraryStore` passes each request to the part that does it. **An arrow means "calls".**

```mermaid
flowchart LR
    store["LibraryStore"]
    account["LibraryAccount"]
    sync["LibrarySync"]
    artwork["Artwork"]
    user["UserData"]
    downloads["StoreDownloads"]
    core["StoreCore"]

    store --> account
    store --> sync
    store --> user
    store --> downloads
    account --> core
    sync --> core
    artwork --> core
    user --> core
    downloads --> core
```

`StoreCore` holds what the parts share: the library in memory, the state that is shown, and the queue that saves. `Artwork` is started by a sync, not by the user. The update checks and the files of an earlier account are parts too, left out here.

`LibrarySession` stands in front of it: it holds the user's own `LibraryStore`, and shows the demo's in its place while the demo runs.

### Downloads

A download has to survive a dark screen and the app's end. **An arrow means "calls".**

```mermaid
flowchart TB
    parts["StoreDownloads"]
    runner["DownloadRunner"]
    worker["DownloadWorker (device)"]
    board["DownloadBoard"]
    transfer["FileTransfer"]
    fetcher["OkHttpFileFetcher (device)"]
    shelf["BookShelf"]

    parts --> runner
    worker --> runner
    runner --> board
    runner --> transfer
    transfer --> fetcher
    transfer --> shelf
```

- **There is one runner for the whole app,** so only one writer for each file.
- **Android may start the app for the job alone.** Then nothing is asked of Paizo but the files' links.
- **A lost connection isn't a failure.** The run waits for the network and goes on with the bytes it has.

### Screens

The state is made apart from the drawing. **An arrow means "calls".**

```mermaid
flowchart TB
    compose["Composables (app)"]
    browser["LibraryBrowser (screens)"]
    actions["LibraryActions (screens)"]
    session["SessionActions (app)"]
    store["LibraryStore"]

    compose --> browser
    browser --> actions
    actions --> session
    session --> store
```

`LibraryActions` is an interface, so `screens` doesn't have to know the app. `SessionActions` stands behind it and passes each action to the library that is shown just then: the user's own or the demo.

## How data moves

### Checking for new titles

What happens when the user asks for new titles. **An arrow is a call, a dotted arrow its answer.**

```mermaid
sequenceDiagram
    participant S as Screen
    participant L as Library
    participant P as Paizo
    participant F as Storage

    S->>L: check for new titles
    loop Until a known title comes
        L->>P: next page
        P-->>L: titles, newest first
        L-->>S: the list, longer
    end
    L->>F: catalog.json, settings.json
    L->>P: details and covers
```

- **Details and covers follow behind the pages,** a batch at a time.
- **If the list was never read to its end,** the same button reads all of it. Only such a full sync drops titles that Paizo no longer lists.
- **What a stopped sync has brought is kept.** The settings then say that the list may have a gap, and that is stored before the titles are.

### Downloading a book

What happens when the user taps Download.

```mermaid
sequenceDiagram
    participant L as Library
    participant J as Download job
    participant P as Paizo
    participant F as Books folder

    L->>L: put it on the list
    L->>J: start
    J->>P: ask for a link
    P-->>J: link
    J->>P: fetch the file
    J->>F: partial file
    J->>F: move or unpack it
    J->>L: record it as downloaded
```

The link isn't stored: a download that goes on later asks for a new one.

## Rules that hold it together

- **Logic never goes in a composable.** It goes in `titles`, `library` or `screens`, where it is tested without a device.
- **`titles`, `library` and `screens` never import Android.** What they need from it is handed in, through `LibraryEnvironment`.
- **`titles` never imports `library`.** It knows no store and no file.
- **A screen reaches the library only through `LibraryActions`,** and reads it only through its state.
- **Only the download job calls the runner's `run`;** in the demo, the demo does.
- **Tags and choices that can't be read are never written over.**
- **A kept password goes out only through the kit's `KeptPassword`,** which stops after a refusal.
- **A book is recorded only once it is whole and in its place.**
- **What another app may read is `OfferedBooks`' to say:** finished downloads, read only. The IDs it gives and the name of `BooksPlace` never change, since other apps keep them with the user's permission.

## What is stored where

Nobody but this app reads its files, except the books: another app reads those once the user has chosen them for it in Android's file picker. An older version of this app may read them all, after a downgrade.

In `Library/`, in the app's own files folder:

| What | File | Owner | Can Paizo give it back? |
| --- | --- | --- | --- |
| What the account owns | `catalog.json` | Storage | Yes |
| Product details | `metadata.json` | Storage | Yes, unless no longer sold |
| When files were last checked | `updatechecks.json` | Storage | Not needed |
| Tags | `userdata.json` | Storage | **No** |
| The user's types and games | `choices.json` | Storage | **No** |
| Whose list it is; an earlier account's files | `libraryOwners.json`, `formerDownloads.json` | Storage | No |
| Settings, and whether the list is complete | `settings.json` | Storage | Not needed |
| Which books are downloaded, and where | `downloads.json` | Storage | No |
| Downloads asked for and not done | `queue.json` | Storage | No |
| Covers | `Covers/` | Stores | Yes |

The first six rows have the Apple app's names and fields. `settings.json`, `downloads.json` and `queue.json` are this app's own.

Elsewhere:

| What | Where | Owner |
| --- | --- | --- |
| The books | `Books/`, in the app's own files folder | Storage |
| The demo's library | `Demo/`, in the app's own files folder | Demo |
| Email address and password | A sealed file in the no-backup folder, its key in the Android Keystore | The kit's accounts |
| Whether Paizo refused the password | An empty file beside it | The kit's accounts |

**Only `userdata.json` and `choices.json` are backed up** or moved to a new device. The books go when the app is removed.

## How it differs from the Apple app

- **Paizo only.** The Apple app also reads DriveThruRPG.
- **A place in the file picker instead of a shared folder.** On Apple's devices the toolkit's apps read Scrollkeeper's list and downloads from a folder they share. Android gives each app a folder of its own, so the user chooses Scrollkeeper's books for an app once, in the file picker. The list of titles isn't offered.
- **The app has a record of its downloads.** The Apple app keeps none and looks for the file where it belongs, since on a Mac a person may move or delete it. Nobody else can change this app's folder, so `downloads.json` says what is there.
- **The store has a lane of its own.** On Apple its state is on the main thread and only the saving runs behind it. Here all of it runs beside the main thread.
- **Downloads are a job of Android's,** which would otherwise stop them soon after the screen goes dark.
- **Titles is a module,** so the compiler keeps it from reaching a store or a file. In the Apple app it is a group within the library.
- **What a screen shows is apart from its drawing,** in the module `screens`, so it can be tested without a device.
- **The password is in a sealed file,** since Android has no Keychain.
