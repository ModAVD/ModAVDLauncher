# 更新说明 / Release notes

用户看得见的改动，请在同一个 PR 里加一个 `<名字>.<类型>.md`。名字用小写字母、数字、`-` 或 `_`，且不能和其他条目重复。类型是 `feat`（新增）、`fix`（修复）、`change`（变更）或 `remove`（移除）。

正文正好两行，中间不空行，都不能有 `--`：第一行中文（不超过 60 字），第二行英文（不超过 120 个字符）。写用户会看到的结果，不写实现细节。只改 CI、文档或开发工具的 PR 不加条目。发过的条目不要改中文或复用文件名。

例如，`home-scroll.fix.md`：

```
再次按主页键会回到应用列表顶部
Pressing Home again scrolls to the top of the app list
```

组件发版时，工作流收录自上个正式版本 tag 以后的新增条目，并按类型分组。ModAVD 整包发版时也会汇总对应版本之间的新条目。

---

For a user-visible change, add a unique `<name>.<type>.md` to the same PR. Use lowercase letters, digits, hyphens or underscores for the name. The type is `feat`, `fix`, `change`, or `remove`.

Write exactly two nonempty lines, with no `--`: Chinese first (at most 60 characters), then English (at most 120 characters). Describe the result users will notice, not the implementation. CI-only, documentation-only and development-only PRs need no entry. Do not edit the Chinese line of a published entry or reuse its filename.

The component Release workflow groups new entries since the previous release tag by type; ModAVD also collects new entries for the relevant component versions when preparing its bundle release.
