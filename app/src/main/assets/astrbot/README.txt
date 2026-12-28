This directory is reserved for the release-managed AstrBot ARM64 userspace.

The release pipeline must place an executable `bin/astrbot-entrypoint` here.
The entrypoint starts AstrBot with the app-private Python 3.12 environment and
must keep all data under this directory. Development builds without that payload
show AstrBot as unavailable while the OneBot bridge remains usable.
