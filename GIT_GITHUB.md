# Git and GitHub by voice

Say: "clone meow", "what changed", "commit this with message fixed timer", "push it", "create branch test", "run the build workflow", "how is the push going".

- Local git uses JGit (`git/GitCore.kt`); repo actions use the existing `RepoOps`.
- A spoken yes is needed for: first push, force push, hard reset, restore, branch or repo delete, visibility change, zip overwrite, files over 90 MB.
- `.env`, key files and GitHub tokens are never committed.
- Commits are authored as "Vani user <vani@localhost>" unless the repo sets user.email.

Not included yet: SSH keys, shallow clone (needs JGit 6), tags, stash, revert, releases, issues, pull requests, collaborators, gists, stars, notifications, WorkEvents.
