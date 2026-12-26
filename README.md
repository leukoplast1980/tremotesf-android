# Rqbit Remote
Android remote control for [rqbit](https://github.com/ikatson/rqbit) BitTorrent server.

This is an independent fork of [Tremotesf](https://github.com/equeim/tremotesf-android) by Alexey Rochev,
which is a remote control for Transmission. It talks to rqbit's HTTP API and doesn't support Transmission.

## Features
- View torrent list, sort it and filter by name, status and directory
- Start, pause and remove torrents with multi-selection
- Add torrents from torrent files and magnet links
- Select which files to download, before and after adding torrent
- View torrent peers
- Set global speed limits
- View server statistics
- Notifications about added and finished torrents
- Multiple servers
- HTTPS, self-signed certificates and client certificate authentication

## Connecting
Start rqbit so that its HTTP API is reachable from the phone, and preferably with a password:
```sh
RQBIT_HTTP_BASIC_AUTH_USERPASS=user:password rqbit --http-api-listen-addr 0.0.0.0:3030 server start /path/to/downloads
```
In the app, add a server with its address, port 3030, and the user name and password under authentication.
Change API path only if rqbit is behind a reverse proxy with a path prefix.

Tested with rqbit 9.1.0.

## Limitations of rqbit's API
- When adding a magnet link, rqbit answers only after it has got the torrent's metadata from peers.
  The torrent appears in the list after that.
- Torrent can't be added in paused state, so the app pauses it right after adding.
- Changed speed limits are lost when rqbit is restarted.
- Downloaded and uploaded amounts of a torrent are counted from the moment it was last started.

## Build
```sh
git clone --recurse-submodules https://github.com/leukoplast1980/tremotesf-android.git
cd tremotesf-android
./gradlew :app:assembleFdroidDebug
```

## License
GPL-3.0-or-later, same as Tremotesf.
