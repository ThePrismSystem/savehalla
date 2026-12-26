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

## Checking a release

Release APKs have a signature from SaveHalla's certificate and a Sigstore signature.
Releases after 0.1.0-alpha.3 also have SLSA provenance. The
[Install section of the README](README.md#install) explains how to check them.
