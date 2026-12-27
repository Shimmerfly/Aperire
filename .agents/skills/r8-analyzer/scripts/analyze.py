import json
import os
import sys


def analyze(path):
    try:
        with open(path, "r") as f:
            data = json.load(f)
    except Exception as e:
        print(f"Error loading JSON: {e}")
        return False

    bi = data.get("build_info", {})
    denom = sum(int(bi.get(k, 0)) for k in ("live_class_count", "live_field_count", "live_method_count"))
    if denom <= 0:
        denom = sum(len(data.get(tbl, [])) for tbl in ("kept_class_info_table", "kept_field_info_table", "kept_method_info_table"))

    c_map = {c.get("id"): set(c.get("constraints", [])) for c in data.get("keep_constraints_table", [])}
    r_map = {r.get("id"): c_map.get(r.get("constraints_id"), set()) for r in data.get("keep_rule_blast_radius_table", [])}

    tot_opt = tot_obf = tot_shr = tot_items = 0
    for tbl in ("kept_class_info_table", "kept_field_info_table", "kept_method_info_table"):
        for i in data.get(tbl, []):
            tot_items += 1
            kb = i.get("kept_by", [])
            if any("DONT_OPTIMIZE" in r_map.get(r, set()) for r in kb):
                tot_opt += 1
            if any("DONT_OBFUSCATE" in r_map.get(r, set()) for r in kb):
                tot_obf += 1
            if any("DONT_SHRINK" in r_map.get(r, set()) for r in kb):
                tot_shr += 1

    globals_src = [g.get("source", "").lower() for g in data.get("global_keep_rule_blast_radius_table", [])]

    def score(cnt, flag):
        if any(flag in src for src in globals_src):
            return 0.0
        return max(0.0, 100.0 - ((cnt / denom * 100) if denom > 0 else 0))

    processed = []
    for r in data.get("keep_rule_blast_radius_table", []):
        br = r.get("blast_radius", {})
        c = len(br.get("class_blast_radius", []))
        fld = len(br.get("field_blast_radius", []))
        m = len(br.get("method_blast_radius", []))
        impact = c + fld + m
        if impact == 0:
            continue
        processed.append({
            "id": r.get("id"),
            "source": r.get("source"),
            "impact": impact,
            "impact_pct": f"{(impact / denom * 100) if denom > 0 else 0.0:.2f}%",
            "classes": c,
            "fields": fld,
            "methods": m,
            "subsumed_by": br.get("subsumed_by", []),
        })
    processed.sort(key=lambda x: x["impact"], reverse=True)

    result = [
        f"Optimization Score: {score(tot_opt, '-dontoptimize'):.2f}%",
        f"Obfuscation Score:  {score(tot_obf, '-dontobfuscate'):.2f}%",
        f"Shrinking Score:    {score(tot_shr, '-dontshrink'):.2f}%",
        "",
        json.dumps({
            "top_5_impact_keep_rules": [r for r in processed if not r["subsumed_by"]][:5],
            "subsumed": [r for r in processed if r["subsumed_by"]],
        }, indent=2),
    ]
    for line in result[:4]:
        print(line)
    os.makedirs("tmp/r8analysis", exist_ok=True)
    out_path = "tmp/r8analysis/analysis_result.txt"
    with open(out_path, "w", encoding="utf-8") as f:
        f.write("\n".join(result))
    print(f"Wrote {out_path}")
    return True


if __name__ == "__main__":
    analyze_path = sys.argv[1] if len(sys.argv) > 1 else "tmp/r8analysis/keepruleradius.json"
    sys.exit(0 if analyze(analyze_path) else 1)
