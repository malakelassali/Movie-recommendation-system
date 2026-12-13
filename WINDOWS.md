# Movie Room on Windows

## Install and launch

Run the Windows x64 MovieRoom MSI and open **MovieRoom** from the Start menu.
The app includes its Java runtime. The portable ZIP alternative can be extracted
to a folder you own. Open MovieRoom.cmd inside the extracted MovieRoom folder.

## Set up MySQL

The installed app reads connection settings from
%LOCALAPPDATA%\MovieRoom\db.properties. Without settings, the title bar says
**session-only demo** and profiles last for the current session.

1. In a checkout of the Movie Room repository, use the supplied Compose and
   environment templates to start MySQL. Follow importing-movielens.md to
   migrate and import the MovieLens 100K dataset.
2. Create the MovieRoom folder under %LOCALAPPDATA%. Copy your working local
   db.properties there. Keep this file private. Use the host port published by
   Compose, such as 3307 if you configured DB_HOST_PORT=3307.
3. Open MovieRoom again and check for **Movie Room - MySQL**. Create a profile,
   save a rating, and reopen the app to verify that the rating persists.
4. If using Evaluation, choose the extracted MovieLens 100K folder that
   contains u1.base, u1.test and u.item. Choose a writable folder for exports.

TMDB artwork uses the TMDB_READ_TOKEN environment variable inherited at launch.
To use a token set in PowerShell for the current session, launch MovieRoom.cmd
from that same terminal.

## Build on a Windows agent

Set JAVA_HOME to a Windows x64 JDK with jlink. The release was built with
OpenJDK 26.0.2.1. Maven Wrapper resolves the pinned project dependencies. For
MSI generation, add the WiX 3 tools (heat, candle and light) to PATH.

Build a portable application image with:

    .\package-windows.ps1 -Version 0.1.0

Or build the ZIP and MSI in a fresh output folder with:

    .\package-windows.ps1 -Version 0.1.0 -Installer

The script runs the unit tests before generating target/windows-0.1.0.
A failure exits with an error. Use a fresh checkout or a new version for a
second build. Run the database integration suite on the verified source commit
as part of the release pipeline.

## Teammate acceptance check

Record the Windows version, source commit and installer version. Install on a
second Windows computer and start the app from the Start menu. Verify that
Discover can find a movie in MySQL, a profile rating survives an app restart,
For you returns recommendations, and training can run in the background.

