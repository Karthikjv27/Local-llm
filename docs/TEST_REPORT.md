# Locie — Test Report

Date: 18 December 2026
Scope: password recovery, app start, document attach, and a full feature check of the backend API.

## 1. How I tested

- I started the full stack: PostgreSQL, Ollama, the Spring Boot backend on port 8081, and the Vite front end on port 5173.
- I ran 26 API checks with a signed-in session. The checks covered login, models, settings, search, documents, commands, chat, export, and password change.
- I ran the command line reset tool with bad and good input.
- I checked the start commands, the reset hint on the login screen, and the change password form in Settings.
- I tested chat and tool approval with the local model `qwen2.5-coder:3b`.
- I did not use a test account. For checks that need a login, I saved the user's password hash, set a temp password, ran the checks, and put the old hash back.

## 2. Results

### 2.1 Password recovery — pass

- `--reset-password` starts without the web app and writes a new BCrypt hash to the database.
- The tool rejects a short password and a password that does not match on the second entry.
- The tool accepts a good password. Sign in works with the new password.
- `reset-password.cmd` and `reset-password.sh` wrap the same command.
- The login screen shows a short hint about the reset command.

### 2.2 Change password while signed in — pass

- `PUT /api/account/password` changes the password when the current password is correct.
- Login works with the new password. Login with the old password returns 401.
- Settings → Account has a form for this change.

### 2.3 Full feature check — 26 of 26 checks pass

| Area | Checks | Result |
|---|---|---|
| Auth | me, setup state, login, logout | pass |
| Models | list installed models | pass |
| Settings | read and update settings | pass |
| Web search | status and a live search with citations | pass |
| Documents | list, upload, search, delete | pass |
| Commands | list allowed commands | pass |
| Metrics | system metrics endpoint | pass |
| Chats | create, rename, stream, regenerate, stats, fork, truncate, delete | pass |
| Export | Markdown and JSON download | pass |
| Account | change password | pass |

### 2.4 Document attach — pass

- A Markdown file uploads and gets indexed. A search finds it at the top of the results.
- A `.exe` file is refused with 400.
- Delete removes the database rows and the stored file.
- The three existing `new_cv (1).pdf` files and `main.py` were kept.

### 2.5 Tool approval — pass after a fix

- Before the fix, tool approval never started with local models.
- Cause: small models like `qwen2.5-coder:3b` print the tool call as plain JSON text, not as a tool call block. The chat service ignored that text.
- Fix: `ChatService` now holds the text when tools are on, reads a JSON tool call from it, and shows the approval prompt. A unit test covers it.
- Live check: the prompt appears with an empty reply. Approve runs the command (`tasklist`). Continue returns the answer ("There are 147 processes...").

## 3. What I could not test

- Voice input needs a real microphone. It was not tested.
- Theme switch and settings were checked by API only, not by clicking in the browser.
- Indexing of a new folder was not tested. Only the existing folder was checked.
- The UI was not clicked through screen by screen after the changes. Check the Settings password form and the tool approval prompt by hand.

## 4. What must be improved

1. **Tool calls from small models.** The text fallback works, but it is a workaround. A model reply that happens to hold JSON near a tool call could be read as a tool call. Keep the parser strict and add a test for a false match.
2. **Voice input test.** Add a manual test step for the microphone, or hide voice input when the browser has no speech support.
3. **UI test coverage.** Most checks ran on the API. Add a few browser-level checks for login, password change, theme, and tool approval so UI breaks are found early.
4. **Reset tool output.** The reset tool prints messages on the console only. It should also say clearly when the user is not found.
5. **Folder indexing test.** Add a test that indexes a new folder and finds a file in it.
6. **Settings screen check.** Confirm by hand that the theme change and the password form work in the browser.

## 5. Summary

The main features work. All 26 API checks pass. Password recovery, password change, document attach, and tool approval work. The open gaps are mainly UI checks and manual checks for voice input and a new folder index.
