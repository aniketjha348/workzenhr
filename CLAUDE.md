# Commit and PR conventions

- Commit messages: plain subject + body, no attribution trailers. Do **not** add
  `Co-Authored-By:` lines for tooling or assistants.
- Pull request bodies: no "Generated with …" footer lines.
- Before every push, locally run all three and they must pass:
  - `cd frontend && npx tsc --noEmit` (whole project, not just changed files)
  - `cd frontend && npx eslint .` (whole project)
  - `cd frontend && bun test`
- Never commit a file that imports a module which is still untracked in the
  working tree. Cross-check `git status` for `??` entries that the changed
  files depend on before committing (this broke `main` in #70).
- Commit everything a change depends on in the same PR — source, its tests,
  and any new files the changed code imports.
