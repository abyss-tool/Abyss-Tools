#!/usr/bin/env python3
"""FG-2 字节扫描报告渲染（Markdown）——从 cleanroom_bytescan.py 拆出（扫描器 1.3，文件行数预算）。
只依赖扫描结果字典；无文件系统副作用。"""
from typing import List


def render_markdown(result: dict, baseline_drift: list, classpath_source: str) -> str:
    s = result["summary"]
    a = result["apk"]
    lines = [
        f"# FG-2 全量字节扫描报告（机器生成）",
        "",
        f"- 扫描时间：{result['generated']}　工具：`{result['tool']}`",
        f"- 产物：`{a['file']}`（{a['bytes']:,} 字节；SHA-256 `{a['sha256']}`；versionName {a['versionName']} / versionCode {a['versionCode']}）",
        f"- 依赖图：`{result['classpath']['configuration']}`（Gradle {result['classpath']['gradleVersion']}）：{result['classpath']['moduleCount']} 个模块构件 / {result['classpath']['artifactFileCount']} 个实际文件 / {result['classpath']['projectModuleCount']} 个项目内模块 / {result['classpath']['edgeCount']} 条依赖边；来源 `{classpath_source}`",
        f"- 许可来源：init script 向仓库取得的 POM `{result['classpath'].get('pomEvidenceCount', 0)}` 份（声明 {result['classpath'].get('pomEvidenceDeclared', 0)}，被拒 {len(result['classpath'].get('pomEvidenceRejected') or {})}；证据集合 SHA-256 `{result['classpath'].get('pomEvidenceSha256') or '—'}`）；分布 {result['summary']['licenseSources']}；缺段按构件内嵌 LICENSE → `tools/cleanroom_license_fallback.json` 证据表；仍不明 = UNCLASSIFIED",
        "",
        "## 1. 判定",
        "",
        f"| 判据 | 结果 |",
        f"|---|---|",
        f"| GPL 家族构件数 | **{len(s['gplFamilyArtifacts'])}** |",
        f"| GPL 字节数（估算，含共享表摊分） | **{s['gplBytes']:,.0f}** |",
        f"| 许可未分类构件 | **{len(s['unclassifiedArtifacts'])}**{'：' + '、'.join(s['unclassifiedArtifacts'][:5]) if s['unclassifiedArtifacts'] else ''} |",
        f"| 未归属条目 | **{s['attribution']['entriesUnattributed']}**（{s['attribution']['bytesUnattributed']:,} 字节） |",
        f"| 未归属 dex 类 | **{s['attribution']['classesUnattributed']}** |",
        f"| 归属歧义（同名资源在多个构件） | **{len(result['ambiguousXml'])}** 条 |",
        f"| 禁入类前缀命中 | **{sum(s['attribution']['forbiddenClassPrefixHits'].values())}** |",
        f"| 基线漂移 | **{len(baseline_drift)}**{'：' + '；'.join(f"{d['kind']} {d['gav']}" for d in baseline_drift[:6]) if baseline_drift else ''} |",
        f"| **技术判定** | **{s['verdictTechnical']}**{'：' + '；'.join(s['failReasons']) if s['failReasons'] else ''} |",
    ]
    for w in s.get("warnings") or []:
        lines.append(f"| ⚠ 告警 | {w} |")
    lines += [
        "",
        "> 技术判定 ≠ 法务签署。FG-2 的最终状态由安全侧 + 发布侧在签署材料上签字后另行记录。",
        "",
        "## 2. 字节归属（按许可家族）",
        "",
        "| 许可家族 | 构件数 | dex 类数 | dex 自有字节 | dex 共享摊分 | 资源 / XML / 原生库字节 | APK 内估算总字节 |",
        "|---|---|---|---|---|---|---|",
    ]
    for fam in ("GPL_FAMILY", "WEAK_COPYLEFT", "UNCLASSIFIED", "PERMISSIVE"):
        f = s["families"].get(fam)
        if not f:
            continue
        lines.append(f"| {fam} | {f['artifacts']} | {f['classes']:,} | {f['dexOwned']:,} | {f['dexShared']:,.0f} | {f['resources'] + f['xml'] + f['native']:,} | {f['estimatedBytes']:,.0f} |")
    own = s["ownCode"]
    lines += [
        f"| OWN（本仓，{own['license']}） | {result['classpath']['projectModuleCount']} 模块 | {own['classes']:,} | {own['dexOwnedBytes']:,} | {own['dexSharedBytes']:,.0f} | {own['resourceBytes']:,} | {own['dexOwnedBytes'] + own['dexSharedBytes'] + own['resourceBytes']:,.0f} |",
        "",
        "字节口径说明：dex 自有字节 = class_def + class_data + code_item + 静态值 + 注解；共享表（字符串 / 类型 / 原型 / id 表 / 头 / map）按各类自有字节比例摊分——同一 dex 内各来源的**自有字节之和 + 共享表 = 该 dex 文件大小**（精确恒等）。",
        "",
        "## 3. 弱著佐权构件（非 GPL，如实列出供负责人裁决）",
        "",
    ]
    weak_entries = [e for e in result["entries"] if e["family"] == "WEAK_COPYLEFT"]
    if weak_entries:
        lines += ["| 构件 | 许可 | 证据 | APK 内估算字节 |", "|---|---|---|---|"]
        for e in weak_entries:
            lines.append(f"| `{e['gav']}` | {e['license']} | {e['licenseEvidence']} | {e['estimatedBytesInApk']:,.0f} |")
    else:
        lines.append("（无）")
    lines += ["", "## 4. 未归属 / 歧义明细", ""]
    if result["unattributed"]:
        lines += ["| 条目 | 字节 | 说明 |", "|---|---|---|"]
        for u in result["unattributed"][:50]:
            lines.append(f"| `{u.get('class') or u['path']}` | {u.get('bytes', 0):,} | {u['how']} |")
    else:
        lines.append("（无未归属条目）")
    if result["ambiguousXml"]:
        lines += ["", "归属歧义的编译 XML：", ""]
        for x in result["ambiguousXml"][:30]:
            lines.append(f"- `{x['path']}`（{x['resource']}）：{'、'.join(x['candidates'])}")
    lines += ["", "## 5. 构件清单（逐条可追溯）", "",
              "| 构件 | 文件（SHA-256 前 12） | 许可 | 家族 | 许可证据 | dex 类 | 估算字节 |",
              "|---|---|---|---|---|---|---|"]
    for e in sorted(result["entries"], key=lambda x: -x["estimatedBytesInApk"]):
        lines.append(f"| `{e['gav']}` | `{e['file']}` ({e['fileSha256'][:12]}) | {e['license'] or '—'} | {e['family']} | {e['licenseEvidence']} | {e['classesInDex']:,} | {e['estimatedBytesInApk']:,.0f} |")
    lines += ["", f"## 6. 自检", "",
              f"- 跨构件重复类：{s['attribution']['duplicateClassCount']}（前 50 见 JSON）",
              f"- 禁入前缀命中：{s['attribution']['forbiddenClassPrefixHits'] or '无'}",
              "", "> 本报告由 `tools/cleanroom_bytescan.py` 生成；机器可读产物见同名 `.json`。", ""]
    return "\n".join(lines)


# ── 自测 ────────────────────────────────────────────────────────────────────
