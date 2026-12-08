# Stale branch recovery — November 5, 2026

All branches below were verified as ancestors of master at 8b99687443774628a0874d720ae4debc5d094165.

| Branch | Commit |
|---|---|
| `codex/github-sync` | `ff185970b0fa735db2a8a3853f387f9ba90e90b9` |
| `codex/pre-db36-master` | `1682301c8698dbc07fc5a2265d600f4cded72645` |
| `codex/pre-db36-sync` | `ff185970b0fa735db2a8a3853f387f9ba90e90b9` |
| `codex/unified-db36` | `f4f8b34c44f7fe25358ff3d4f58f4e6a649def21` |

Recreate a local branch:

```powershell
git branch codex/github-sync ff185970b0fa735db2a8a3853f387f9ba90e90b9
git branch codex/pre-db36-master 1682301c8698dbc07fc5a2265d600f4cded72645
git branch codex/pre-db36-sync ff185970b0fa735db2a8a3853f387f9ba90e90b9
git branch codex/unified-db36 f4f8b34c44f7fe25358ff3d4f58f4e6a649def21
```

Restore a branch on GitHub after recreating it:

```powershell
git push -u origin <branch-name>
```

Deleted GitHub branches: codex/github-sync and codex/unified-db36.
The pre-db36 branches existed only locally.
