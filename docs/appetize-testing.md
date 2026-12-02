# Disposable Appetize testing via GitHub Codespaces

**Testing only, never production or real personal data.** The preview is a development API with incomplete moderation, privacy, deletion and abuse protection. It is not suitable for public users. The unguessable URL is a bearer secret: anyone with it can reach the demo. Browser history, Codespaces infrastructure, Appetize and proxies may retain it. Do not publish or share it; do not paste it into issue comments or screenshots. No local access logs are written, but proxy logs are outside our control. This is not a replacement for a production gateway or access control.

The earlier Arena preview did not route reliably to Appetize (502 for the user; an independent GitHub-hosted check received 403 before reaching the application). It is stopped. `localhost` and `10.0.2.2` point to the Appetize device or its own host, not your Codespace. We have tested the preview gateway and registration locally; **Codespaces port forwarding and real Appetize sessions have not yet been verified**.

## Start a disposable server

1. On GitHub, select the branch containing `backend/app/run_preview.py`. Click **Code → Codespaces → Create codespace on this branch**. You may need to enable Codespaces or accept usage/billing terms in GitHub. The included devcontainer requests Python 3.11 and may take several minutes to start. Start no service on a real database.
2. In the Codespaces terminal (at the repository root), run:

   ```bash
   python3 -m venv .venv
   .venv/bin/python -m pip install -r backend/requirements.txt
   cd backend
   ../.venv/bin/python -m app.run_preview
   ```

3. Wait for the line `API address for the mobile apps: https://...`. Keep the terminal and Codespace running. A new, random URL secret and JWT signing key are generated each time the server starts. No secret needs to be entered or saved in GitHub. The isolated database `backend/appetize_demo.db` is ignored by Git and contains only fake test data. Existing test accounts can persist in the Codespace between starts; old signed-in sessions will be invalid after restart. Deleting the Codespace also deletes its data.
4. Open the **Ports** tab in the Codespace. Find port **8000**. If absent, choose **Add port** and enter `8000`. Right-click it → **Port Visibility → Public**. GitHub normally makes ports private, which requires GitHub browser authentication and cannot be used by the Appetize apps. GitHub may disallow public ports by policy. The internal protocol remains HTTP; the externally supplied `https://...app.github.dev` forwarding URL uses HTTPS. Do not switch the port's internal protocol to HTTPS: the server itself does not provide TLS and GitHub may make it private.
5. Copy the *full* API address from the terminal. In a **private/incognito** browser window, open that URL with `/health` appended. You should see `{"status":"ok"}`. A GitHub login page or redirect means the port is private; 404 means the path was copied incorrectly or the server restarted. If it fails, do not continue to Appetize and do not share the secret URL in public.
6. In both Appetize apps, on the sign-in screen replace the default API address with the complete printed HTTPS address **without `/health`**. Create fictional test accounts. All sign-in and API state is shared through this one server. Use the same address on both platforms.

Keep port 8000 public only while actively testing. When finished, stop the process with Ctrl+C and set the port back to **Private** or stop the Codespace. A stopped/idle Codespace causes connection failures; after restart repeat the process, change port visibility again if necessary, and enter the newly printed address. Free quotas, charges, availability and port policy depend on your GitHub account.

## App artifacts

The simulator-target iOS build and Android debug APK were produced by [Appetize workflow run 46894976633](https://github.com/FredTheFork/SWOLO/actions/runs/46894976633). Under **Artifacts**, download each. Unzip the outer Android artifact and upload `app-debug.apk`; unzip the outer iOS artifact and upload the inner `SWOLO-iOS-simulator.zip` **without unzipping it**. GitHub artifacts expire (the workflow sets seven days). For later builds use the latest successful **Appetize builds** run. Builds containing improved connection-error messages can replace the uploaded builds but are not required to use the API address.

## Troubleshooting

- **502/503:** the server, Codespace, or forwarded port may be unavailable. Try the full secret URL plus `/health` in an incognito browser; check the terminal, port visibility and that the URL is from the current run. Never use Arena's old address.
- **Unexpected end of stream / network failure:** check HTTPS URL, port visibility and connectivity. `10.0.2.2` works for a local Android emulator's host, not Appetize.
- **GitHub sign-in page:** the forwarded port is private; make it public only during the test.
- **404:** verify the full secret path, without spaces; the secret rotates on server restart.
- **401:** sign in again. This is a different server/database from previous local runs.
- **Sign-in/sign-up validation:** use a fictional email, a unique username, and a test-only password of at least 10 characters. Do not share passwords or URLs in chat.
