"""
Generates synthetic, 100%-grounded SFT training & eval datasets in Hugging Face `messages` JSONL
format matching Blupie's exact runtime prompt layout from `GroundedFinancialContextBuilder.kt`.

Usage:
    python training/generate_blupie_dataset.py --train-size 2200 --eval-size 220 --seed 42
"""

from __future__ import annotations

import argparse
import json
import random
from pathlib import Path

SYSTEM_INSTRUCTION = (
    "You are Blupie, a concise offline spending assistant.\n"
    "Answer the user's question directly in 1-3 short sentences using only the ₹ numbers "
    "in the provided data. Never invent transactions or totals."
)

CATEGORIES = [
    ("Food", ["Zomato lunch", "Swiggy dinner", "Filter coffee", "Chai & samosa", "Blinkit groceries", "Mohapatra momos", "ganne ka juice Piya", "Ankit bought chicken", "got Icecream for deba", "Biryani"], ["Zomato", "Swiggy", "Chai Point", "Blinkit", "Third Wave"]),
    ("Travel", ["Uber cab", "Metro recharge", "Auto rickshaw", "petrol daaldia", "Rapido kiya", "auto to Mela", "Train ticket"], ["Uber", "DMRC", "Rapido", "IndianOil", "IRCTC"]),
    ("Shopping", ["Running shoes", "Phone cable", "Cotton shirt", "Cooking oil from reliance", "Amazon order", "onion 250g", "Backpack"], ["Amazon", "Flipkart", "Myntra", "Reliance", "Decathlon"]),
    ("Bills", ["WiFi broadband", "Electricity bill", "recharged 2gb", "Rent transfer", "OTT subscription"], ["Airtel", "BESCOM", "Jio", "Landlord"]),
    ("Health", ["Apollo pharmacy", "Gym membership", "beard trimming", "Clinic visit", "Vitamins"], ["Apollo", "Cult.fit", "1mg"]),
    ("Entertainment", ["Movie tickets", "AnimeMela tickets", "Spotify plan", "Weekend outing", "Bowling"], ["BookMyShow", "PVR", "Spotify"]),
    ("Other", ["got an Icecream for deba", "auto to Mela japan", "Rapido kiya bhondu", "beard trimming", "Ankit bought chicken", "recharged 2gb", "petrol daaldia", "Cooking oil from reliance", "ganne ka juice Piya", "2 tickets for AnimeMela", "Mohapatra momos"], ["Local shop", "UPI", "Reliance", "Rapido"]),
]

SPENT_ON_TARGETS = ["Me", "me", "ME", "Friends", "me and Mine", "Family", "Partner"]

ALTERNATIVES = [
    "Brew coffee at home",
    "Carry lunch from home",
    "Take the metro instead of cab",
    "Wait 24 hours before buying",
    "Cook dinner on weekdays",
    "idk",
    "idk man",
    "stay hungry",
    "nothing bro, bhojan is necessary",
]

MONTH_LABELS = [
    ("Dec 2026", "Nov 2026"),
    ("Nov 2026", "Oct 2026"),
    ("Oct 2026", "Sep 2026"),
    ("Jan 2027", "Dec 2026"),
]


def fmt_inr(rupees: int) -> str:
    """Format integer rupees with Indian comma grouping (e.g. ₹1,23,456)."""
    if rupees < 0:
        return f"-{fmt_inr(-rupees)}"
    s = str(rupees)
    if len(s) <= 3:
        return f"₹{s}"
    last3 = s[-3:]
    rest = s[:-3]
    parts = []
    while len(rest) > 2:
        parts.append(rest[-2:])
        rest = rest[:-2]
    if rest:
        parts.append(rest)
    return "₹" + ",".join(reversed(parts)) + "," + last3


def make_scenario(rng: random.Random) -> dict:
    period_label, prev_label = rng.choice(MONTH_LABELS)
    num_cats = rng.randint(2, 4)
    chosen_cats = rng.sample(CATEGORIES, k=num_cats)
    # 30% of scenarios simulate most spends falling under "Other" (common real-world pattern)
    other_heavy = rng.random() < 0.30
    if other_heavy and all(c[0] != "Other" for c in chosen_cats):
        chosen_cats[0] = CATEGORIES[-1]

    cat_stats = []
    entries = []
    for idx, (cat_name, reasons, merchants) in enumerate(chosen_cats):
        count = rng.randint(5, 14) if (other_heavy and cat_name == "Other") else rng.randint(1, 7)
        cat_total = 0
        for _ in range(count):
            amt = rng.choice([20, 29, 34, 47, 50, 60, 65, 70, 100, 110, 169, 231, 350, 499, 750, 1200, 1850])
            cat_total += amt
            day = rng.randint(1, 28)
            month_short = period_label.split()[0]
            reason = rng.choice(reasons)
            merchant = rng.choice(merchants)
            spent_on = rng.choice(SPENT_ON_TARGETS) if rng.random() < 0.45 else None
            entries.append(
                {
                    "date": f"{day:02d} {month_short}",
                    "category": cat_name,
                    "amount": amt,
                    "reason": reason,
                    "merchant": merchant,
                    "spent_on": spent_on,
                    "state": "CONFIRMED",
                }
            )
        cat_stats.append((cat_name, cat_total, count))

    cat_stats.sort(key=lambda x: x[1], reverse=True)
    total_spend = sum(c[1] for c in cat_stats)
    total_count = sum(c[2] for c in cat_stats)
    avg_spend = max(1, total_spend // total_count)

    prev_total = int(total_spend * rng.uniform(0.6, 1.45))
    prev_count = max(1, total_count + rng.randint(-5, 5))

    paused_count = rng.randint(0, 4)
    paused_sum = sum(rng.choice([150, 299, 450, 999, 1499]) for _ in range(paused_count))
    lifetime_paused_count = paused_count + rng.randint(0, 6)
    lifetime_paused_sum = paused_sum + (lifetime_paused_count - paused_count) * rng.choice([250, 500])

    entries.sort(key=lambda e: e["amount"], reverse=True)
    top_entries = entries[:5]

    spent_on_map: dict[str, int] = {}
    for e in entries:
        if e["spent_on"]:
            spent_on_map[e["spent_on"]] = spent_on_map.get(e["spent_on"], 0) + e["amount"]
    spent_on_sorted = sorted(spent_on_map.items(), key=lambda x: x[1], reverse=True)[:3]

    alt = rng.choice(ALTERNATIVES) if rng.random() < 0.55 else None
    pending_count = rng.randint(1, 2) if rng.random() < 0.25 else 0
    pending_sum = pending_count * rng.choice([199, 350, 620])

    return {
        "period": period_label,
        "prev_period": prev_label,
        "total_spend": total_spend,
        "total_count": total_count,
        "avg_spend": avg_spend,
        "prev_total": prev_total,
        "prev_count": prev_count,
        "cat_stats": cat_stats,
        "paused_sum": paused_sum,
        "paused_count": paused_count,
        "lifetime_paused_sum": lifetime_paused_sum,
        "lifetime_paused_count": lifetime_paused_count,
        "top_entries": top_entries,
        "spent_on": spent_on_sorted,
        "alt": alt,
        "pending_count": pending_count,
        "pending_sum": pending_sum,
    }


def render_facts(
    s: dict,
    include_comparison: bool = False,
    focused_cat: tuple[str, int, int] | None = None,
    keyword_match: tuple[str, int, int] | None = None,
    include_reflections: bool = False,
    include_pending: bool = False,
) -> str:
    lines = [
        f"Period: {s['period']}",
        f"Confirmed spend: {fmt_inr(s['total_spend'])} ({s['total_count']} spends, avg {fmt_inr(s['avg_spend'])})",
    ]
    if include_comparison:
        delta = s["total_spend"] - s["prev_total"]
        pct = round((delta / s["prev_total"]) * 100) if s["prev_total"] > 0 else 0
        if delta > 0:
            diff_str = f"+{fmt_inr(delta)} higher (+{pct}%)"
        elif delta < 0:
            diff_str = f"-{fmt_inr(-delta)} lower ({pct}%)"
        else:
            diff_str = "same"
        lines.append(
            f"Prev period ({s['prev_period']}): {fmt_inr(s['prev_total'])} ({s['prev_count']} spends) · Diff: {diff_str}"
        )
    if focused_cat is not None:
        cname, csum, ccnt = focused_cat
        lines.append(f"Focused [{cname} in {s['period']}]: {fmt_inr(csum)} across {ccnt} spend(s)")
    if keyword_match is not None:
        kw, kcnt, ksum = keyword_match
        lines.append(f"Keyword match [{kw}]: {kcnt} confirmed ({fmt_inr(ksum)}), {kcnt} total entries")

    cat_parts = []
    for cname, csum, ccnt in s["cat_stats"][:4]:
        pct = round((csum / s["total_spend"]) * 100) if s["total_spend"] > 0 else 0
        cat_parts.append(f"{cname} {fmt_inr(csum)} ({pct}%, {ccnt})")
    lines.append(f"Categories ({s['period']}): {', '.join(cat_parts)}")
    lines.append(
        f"Paused: {fmt_inr(s['paused_sum'])} saved in {s['period']} ({s['paused_count']}) · "
        f"{fmt_inr(s['lifetime_paused_sum'])} lifetime ({s['lifetime_paused_count']})"
    )
    if s["spent_on"]:
        so_str = ", ".join(f"{who} {fmt_inr(amt)}" for who, amt in s["spent_on"])
        lines.append(f"Spent on: {so_str}")
    if include_pending or s["pending_count"] > 0:
        lines.append(f"Pending reconciliation: {s['pending_count']} ({fmt_inr(s['pending_sum'])})")
    if include_reflections or s["alt"]:
        parts = []
        if include_reflections:
            parts.append("Reflections: 3 Worth, 2 Neutral, 1 Skip")
        if s["alt"]:
            parts.append(f'Alternatives: "{s["alt"]}"')
        lines.append(" | ".join(parts))

    if s["top_entries"]:
        lines.append(f"Relevant entries ({len(s['top_entries'])}):")
        for e in s["top_entries"]:
            extra = []
            if e["spent_on"]:
                extra.append(f"for:{e['spent_on']}")
            extra.append(f"to:{e['merchant']}")
            suffix = f" ({', '.join(extra)})"
            lines.append(f"- {e['date']} | {e['category']} | {fmt_inr(e['amount'])} | {e['reason']}{suffix}")

    return "\n".join(lines)


def build_user_message(facts: str, question: str, context: str | None = None, prior_qa: tuple[str, str] | None = None) -> str:
    parts = []
    if context:
        parts.append(f"Context: {context}")
    if prior_qa:
        parts.append(f"Prior Q: {prior_qa[0]}")
        parts.append(f"Prior A: {prior_qa[1]}")
        parts.append("")
    parts.append("My spending data:")
    parts.append(facts)
    parts.append("")
    parts.append(question)
    return "\n".join(parts)


def sample_example(rng: random.Random) -> dict:
    kind = rng.choices(
        population=[
            "top_spend",
            "total_spend",
            "category_focus",
            "keyword_match",
            "keyword_empty",
            "comparison",
            "paused",
            "advice",
            "pending",
            "followup",
            "identity",
            "empty_ledger",
        ],
        weights=[18, 12, 14, 10, 5, 10, 8, 8, 4, 6, 5, 4],
        k=1,
    )[0]

    s = make_scenario(rng)

    if kind == "empty_ledger":
        q = rng.choice([
            "Where did my money go?",
            "How much did I spend this month?",
            "Where did I spend the most?",
            "Show my food expenses",
        ])
        facts = f"Period: {s['period']}\nLedger status: No spends recorded in Blupie yet."
        a = f"No spends are recorded in Blupie for {s['period']} yet. Log a spend first and I'll break it down for you."
        return to_record(build_user_message(facts, q), a)

    if kind == "identity":
        q = rng.choice([
            "Who are you?",
            "Who are u?",
            "What can you do?",
            "Sup?",
            "What's up?",
            "How can you help me?",
        ])
        facts = render_facts(s)
        a = (
            f"I'm Blupie, your offline spending assistant. In {s['period']} you've spent "
            f"{fmt_inr(s['total_spend'])} across {s['total_count']} spends—ask me about any category, merchant, or your paused savings."
        )
        return to_record(build_user_message(facts, q), a)

    if kind == "top_spend":
        top_cat, top_sum, top_cnt = s["cat_stats"][0]
        top_entry = s["top_entries"][0]
        q = rng.choice([
            "Where did I spend the most?",
            "Where did I spent the most",
            "Where did most of my money go this month?",
            "Can u be precise and tell me properly where did I spent?",
            "What was my biggest expense?",
            "Break down my top spending",
        ])
        facts = render_facts(s)
        pct = round((top_sum / s["total_spend"]) * 100) if s["total_spend"] > 0 else 0
        if "precise" in q.lower() or "properly" in q.lower() or "break down" in q.lower():
            second = s["cat_stats"][1]
            if top_cat == "Other" and len(s["top_entries"]) >= 2:
                e2 = s["top_entries"][1]
                a = (
                    f"In {s['period']}, you spent {fmt_inr(s['total_spend'])} total, mostly under {top_cat} "
                    f"({fmt_inr(top_sum)}, {pct}%). Your top entries were {top_entry['reason']} ({fmt_inr(top_entry['amount'])}) "
                    f"and {e2['reason']} ({fmt_inr(e2['amount'])})."
                )
            else:
                a = (
                    f"In {s['period']}, you spent {fmt_inr(s['total_spend'])} total, led by {top_cat} at "
                    f"{fmt_inr(top_sum)} ({pct}%, {top_cnt} spends) and {second[0]} at {fmt_inr(second[1])}. "
                    f"Your largest single spend was {fmt_inr(top_entry['amount'])} for {top_entry['reason']} ({top_entry['merchant']})."
                )
        else:
            if top_cat == "Other":
                a = (
                    f"Most of your {s['period']} spending ({fmt_inr(top_sum)} out of {fmt_inr(s['total_spend'])}) is under {top_cat}, "
                    f"led by {top_entry['reason']} ({fmt_inr(top_entry['amount'])})."
                )
            else:
                a = (
                    f"You spent the most on {top_cat} in {s['period']}: {fmt_inr(top_sum)} across {top_cnt} spends ({pct}% of {fmt_inr(s['total_spend'])}). "
                    f"Your biggest single entry was {fmt_inr(top_entry['amount'])} on {top_entry['reason']}."
                )
        return to_record(build_user_message(facts, q), a)

    if kind == "total_spend":
        q = rng.choice([
            f"How much did I spend in {s['period']}?",
            "What is my total spending this month?",
            "Give me a quick summary of my spending",
            "What is my average spend?",
        ])
        facts = render_facts(s)
        top_cat, top_sum, _ = s["cat_stats"][0]
        a = (
            f"In {s['period']}, you spent {fmt_inr(s['total_spend'])} across {s['total_count']} spends "
            f"(averaging {fmt_inr(s['avg_spend'])} per spend). Your top category was {top_cat} at {fmt_inr(top_sum)}."
        )
        return to_record(build_user_message(facts, q), a)

    if kind == "category_focus":
        cname, csum, ccnt = rng.choice(s["cat_stats"])
        q = rng.choice([
            f"How much did I spend on {cname.lower()}?",
            f"Show my {cname.lower()} spending in {s['period']}",
            f"Summarize my {cname.lower()} expenses",
        ])
        facts = render_facts(s, focused_cat=(cname, csum, ccnt))
        pct = round((csum / s["total_spend"]) * 100) if s["total_spend"] > 0 else 0
        a = f"You spent {fmt_inr(csum)} on {cname} in {s['period']} across {ccnt} spend(s), which is {pct}% of your {fmt_inr(s['total_spend'])} total."
        return to_record(build_user_message(facts, q), a)

    if kind == "keyword_match":
        entry = rng.choice(s["top_entries"])
        kw = entry["merchant"].lower()
        matching = [e for e in s["top_entries"] if e["merchant"].lower() == kw]
        ksum = sum(e["amount"] for e in matching)
        kcnt = len(matching)
        q = rng.choice([
            f"How much did I spend on {entry['merchant']}?",
            f"Show my {entry['merchant']} spends",
        ])
        facts = render_facts(s, keyword_match=(kw, kcnt, ksum))
        a = f"You have {kcnt} confirmed {entry['merchant']} spend(s) totaling {fmt_inr(ksum)} in {s['period']}."
        return to_record(build_user_message(facts, q), a)

    if kind == "keyword_empty":
        kw = rng.choice(["starbucks", "netflix", "uber", "flipkart", "myntra"])
        q = f"How much did I spend on {kw}?"
        facts = render_facts(s, keyword_match=(kw, 0, 0))
        a = f"No {kw} spends were found in {s['period']} (₹0)."
        return to_record(build_user_message(facts, q), a)

    if kind == "comparison":
        q = rng.choice([
            "Compare this month vs last month",
            f"How does {s['period']} compare to {s['prev_period']}?",
            "Did I spend more or less than last month?",
        ])
        facts = render_facts(s, include_comparison=True)
        delta = s["total_spend"] - s["prev_total"]
        pct = round((delta / s["prev_total"]) * 100) if s["prev_total"] > 0 else 0
        if delta > 0:
            a = (
                f"You spent {fmt_inr(s['total_spend'])} in {s['period']} vs {fmt_inr(s['prev_total'])} in {s['prev_period']}, "
                f"which is {fmt_inr(delta)} higher (+{pct}%)."
            )
        elif delta < 0:
            a = (
                f"You spent {fmt_inr(s['total_spend'])} in {s['period']} vs {fmt_inr(s['prev_total'])} in {s['prev_period']}, "
                f"saving {fmt_inr(-delta)} ({pct}%)."
            )
        else:
            a = f"Your spending in {s['period']} ({fmt_inr(s['total_spend'])}) is the same as {s['prev_period']}."
        return to_record(build_user_message(facts, q), a)

    if kind == "paused":
        q = rng.choice([
            "How much did I save by pausing?",
            "Show my paused savings",
            "How much impulse spending did I skip?",
        ])
        facts = render_facts(s)
        a = (
            f"You saved {fmt_inr(s['paused_sum'])} by pausing {s['paused_count']} spend(s) in {s['period']}, "
            f"and {fmt_inr(s['lifetime_paused_sum'])} lifetime across {s['lifetime_paused_count']} paused spends."
        )
        return to_record(build_user_message(facts, q), a)

    if kind == "advice":
        top_cat, top_sum, _ = s["cat_stats"][0]
        q = rng.choice([
            "Which impulse spends could I cut next?",
            "Where can I cut back?",
            "Give me one mindful spending tip from my data",
        ])
        facts = render_facts(s, include_reflections=True)
        trivial_alts = {"idk", "idk man", "stay hungry", "nothing bro, bhojan is necessary"}
        alt_note = (
            f' Try your saved alternative: "{s["alt"]}".'
            if s["alt"] and s["alt"].lower() not in trivial_alts
            else ""
        )
        a = (
            f"{top_cat} is your highest category at {fmt_inr(top_sum)} in {s['period']}, so trimming even a couple of {top_cat.lower()} spends will help most."
            f"{alt_note}"
        )
        return to_record(build_user_message(facts, q), a)

    if kind == "pending":
        q = rng.choice([
            "Any pending payments?",
            "Check unconfirmed transactions",
        ])
        facts = render_facts(s, include_pending=True)
        if s["pending_count"] > 0:
            a = f"You have {s['pending_count']} pending transaction(s) totaling {fmt_inr(s['pending_sum'])} waiting for confirmation."
        else:
            a = "You have 0 pending transactions right now (₹0)."
        return to_record(build_user_message(facts, q), a)

    # followup
    top_cat, top_sum, top_cnt = s["cat_stats"][0]
    top_entry = s["top_entries"][0]
    ctx = f"Topic: {top_cat} · {s['period']}; {s['period']}: {fmt_inr(s['total_spend'])} ({s['total_count']})"
    prior_qa = (
        f"How much did I spend on {top_cat.lower()}?",
        f"You spent {fmt_inr(top_sum)} on {top_cat} across {top_cnt} spends.",
    )
    q = rng.choice(["Which one was the biggest?", "Break it down", "Tell me more"])
    facts = render_facts(s, focused_cat=(top_cat, top_sum, top_cnt))
    a = (
        f"Your top {s['period']} entry was {fmt_inr(top_entry['amount'])} for {top_entry['reason']} ({top_entry['merchant']}), "
        f"out of {fmt_inr(top_sum)} total in {top_cat}."
    )
    return to_record(build_user_message(facts, q, context=ctx, prior_qa=prior_qa), a)


def to_record(user_text: str, assistant_text: str) -> dict:
    return {
        "messages": [
            {"role": "system", "content": SYSTEM_INSTRUCTION},
            {"role": "user", "content": user_text},
            {"role": "assistant", "content": assistant_text},
        ]
    }


def write_jsonl(path: Path, rows: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8") as f:
        for row in rows:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--train-size", type=int, default=2200)
    parser.add_argument("--eval-size", type=int, default=220)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--out-dir", type=Path, default=Path("training/data"))
    args = parser.parse_args()

    rng = random.Random(args.seed)
    train_rows = [sample_example(rng) for _ in range(args.train_size)]
    eval_rows = [sample_example(rng) for _ in range(args.eval_size)]

    write_jsonl(args.out_dir / "train.jsonl", train_rows)
    write_jsonl(args.out_dir / "eval.jsonl", eval_rows)
    print(f"Wrote {len(train_rows)} train and {len(eval_rows)} eval examples to {args.out_dir}")


if __name__ == "__main__":
    main()
