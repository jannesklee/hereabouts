# Nextcloud App Store — Release & Signing Guide

How a release gets from a git tag into the Nextcloud App Store.

- **GitHub** builds the package: pushing a tag `vX.Y.Z` runs `.github/workflows/release.yml`, which creates the GitHub release with `hereabouts-X.Y.Z.tar.gz`. GitHub never sees the signing key.
- **The maintainer's laptop** signs and publishes: `scripts/release-appstore.sh X.Y.Z` downloads that package, signs it with the private key (stored gpg-encrypted, decrypted with the Nitrokey only for the signing), checks the signature, and hands the download link plus signature to apps.nextcloud.com.

Everything below lives in `~/.nextcloud/certificates/`.

---

## One-time setup

### 1. Key pair and certificate (done)

The key pair was generated locally (`openssl req -nodes -newkey rsa:4096 -keyout hereabouts.key -out hereabouts.csr -subj "/CN=hereabouts"`), and the CSR was signed by Nextcloud in [nextcloud/app-certificate-requests#1483](https://github.com/nextcloud/app-certificate-requests/pull/1483). Save the certificate from that PR as `~/.nextcloud/certificates/hereabouts.crt`. It's public; only the key is secret.

PRs to that repo need the full PR template (DCO box, AI disclosure), and every commit a `Signed-off-by` line added by the human author.

### 2. Encrypt the private key with the Nitrokey

```bash
cd ~/.nextcloud/certificates
gpg --card-status
```

"Encryption key" must show a fingerprint, not `[none]`. If it's empty, set up the card first (`gpg --card-edit`, then `admin`, `generate`).

```bash
# Encrypted to the Nitrokey: this is the copy the release script uses
gpg --encrypt --recipient <FINGERPRINT> --output hereabouts.key.gpg hereabouts.key
# Backup with a passphrase, keep it offline (e.g. a USB stick in a drawer)
gpg --symmetric --cipher-algo AES256 --output hereabouts.key.backup.gpg hereabouts.key
# Both must print OK before the plain key goes
gpg --decrypt hereabouts.key.gpg | cmp - hereabouts.key && echo OK
gpg --decrypt hereabouts.key.backup.gpg | cmp - hereabouts.key && echo OK
shred -u hereabouts.key
```

Keep the backup: without the key, new releases need a new certificate, and re-registering the app on apps.nextcloud.com deletes all its existing releases.

### 3. Register the app on apps.nextcloud.com

1. Log in at `https://apps.nextcloud.com` (an account with a GitHub login works)
2. Open `https://apps.nextcloud.com/developer/apps/new`
3. Paste the contents of `hereabouts.crt` into **Certificate**
4. Create the ownership proof (gpg asks for the Nitrokey PIN):
   ```bash
   echo -n "hereabouts" | openssl dgst -sha512 -sign <(gpg --decrypt ~/.nextcloud/certificates/hereabouts.key.gpg) | openssl base64
   ```
5. Paste the output into **Signature** and submit

### 4. API token

On apps.nextcloud.com: **Account → API Token**. The release script asks for it each time (input hidden). To skip that, store it encrypted like the key:

```bash
read -rs T && printf %s "$T" | gpg --encrypt --recipient <FINGERPRINT> --output ~/.nextcloud/certificates/appstore-token.gpg; unset T
```

(Paste the token after the first command and press Enter; nothing is shown.)

---

## Per-release checklist

0. Compatibility test on every Nextcloud version `info.xml` claims (fresh servers in Docker, all checks must pass):
   ```bash
   npm run build
   docker compose -f docker-compose.compat.yml up -d
   scripts/compat-test.sh
   docker compose -f docker-compose.compat.yml down -v
   ```
   When `max-version` goes up, add that version to `docker-compose.compat.yml` and the script's default list.
1. `CHANGELOG.md`: turn the `## X.Y.Z – unreleased` heading into `## X.Y.Z – YYYY-MM-DD`. The App Store shows the section under the heading that starts with `## X.Y.Z` (also `## [X.Y.Z]` or `## vX.Y.Z`).
2. `appinfo/info.xml`: `<version>X.Y.Z</version>`. The workflow refuses a tag that doesn't match it.
3. Commit and push.
4. Tag: `git tag vX.Y.Z && git push origin vX.Y.Z`
5. Wait until the **Release** workflow on GitHub (repo → Actions) has finished and the release shows `hereabouts-X.Y.Z.tar.gz`.
6. Test run, uploads nothing: `scripts/release-appstore.sh X.Y.Z --dry-run`
7. Publish: `scripts/release-appstore.sh X.Y.Z` (asks for the Nitrokey PIN, the token unless stored, and a final yes)
8. Check `https://apps.nextcloud.com/apps/hereabouts`

If the upload fails, the script prints the App Store's answer. Uploading the same version again replaces it (HTTP 200 instead of 201), so after a fix just run step 7 again.

---

## App Store rules worth knowing

- Archive: at most 20 MB, exactly one top folder named `hereabouts`, no `.git`. `.nextcloudignore` decides what goes in; the release script checks the rest.
- `appinfo/info.xml` is validated against `https://apps.nextcloud.com/schema/apps/info.xsd`. Check before tagging: `curl -fsSLO https://apps.nextcloud.com/schema/apps/info.xsd && xmllint --noout --schema info.xsd appinfo/info.xml`
- Screenshots: at most 2 MiB each. `info.xml` loads them from `img/` on GitHub's `main` branch.
- The `<description>` in `info.xml` is shown as Markdown on the store page.

---

## How signing works (background)

The App Store gets only a download link, so it can't know whether the file was changed on GitHub's side. The signature proves it wasn't: `openssl dgst -sha512 -sign` over the exact `.tar.gz`, checked by the store against the certificate it has on file (which Nextcloud signed), and again by every Nextcloud server that installs the app.

Nextcloud also knows a second, optional signature: `appinfo/signature.json` from `occ integrity:sign-app`, with a hash of every file. Nextcloud only checks it for apps that ship one (`Checker::runInstanceVerification`), and creating it needs a running Nextcloud, so Hereabouts doesn't ship one.
