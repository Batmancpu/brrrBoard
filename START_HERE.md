# Start Here — brrBoard AI Handover

To pick up seamlessly in a new chat, read these two files in full:

1. **[AGENTS.md](AGENTS.md)** — permanent product, privacy, signing, CI, and communication rules.
2. **[PROJECT_CONTEXT.md](PROJECT_CONTEXT.md)** — live release baseline, active bugs (WhatsApp secret code), upcoming work (BR Brain), and durable lessons.

For release/CI/fingerprint procedures, see [.agents/skills/brrrboard-release-and-verify/SKILL.md](.agents/skills/brrrboard-release-and-verify/SKILL.md).

Then verify live state before editing: `git status`, `git log -n 5 --oneline`, `gh run list --limit 5`, and `gh release list --limit 5`.
Do not preload old plans, logs, or archives unless referenced for the specific task.
