# Security policy

## Reporting a vulnerability

Report suspected vulnerabilities through GitHub's private vulnerability
reporting: [open a private report](https://github.com/ThePrismSystem/savehalla/security/advisories/new),
or open this repository's **Security** tab and choose **Report a vulnerability**.
The report stays private until a fix is published.

Do not open a public issue for a vulnerability.

## Supported versions

Security fixes go into the latest release. If there are no releases, they go into
`main`.

## Scope

SaveHalla's helper runs as root, so these problems are important:

- An app without root can make the helper read, write or run something.
- A path, link or file makes the helper leave the folders of the emulator that it works for.
- A save, game file or answer from RomM makes SaveHalla run code or write outside those folders.
- An update installs that does not have SaveHalla's certificate.
- The RomM token gets out of the app.

These limits are known, and are not vulnerabilities:

- An app that already has root can control the helper and read all of SaveHalla's data.
- With the Run script as Root menu, an app with access to `Download` can change the start file before you
  choose it. [How the helper starts](docs/how-it-works.md#how-the-helper-starts) has a warning about this.
- The name of the helper's socket is public, and a different app can take it first. SaveHalla then refuses
  to connect, because that app does not run as root.
- An `http://` connection to RomM has no encryption. SaveHalla tells you this before you use one.

## Checking a release

Release APKs have a signature from SaveHalla's certificate and a Sigstore signature.
Releases after 0.1.0-alpha.3 also have SLSA provenance. The
[Install section of the README](README.md#install) explains how to check them.
