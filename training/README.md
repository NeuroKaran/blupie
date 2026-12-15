# Fine-Tuning Gemma 3 (270M / 1B) for Blupie

This folder contains the end-to-end LoRA SFT pipeline tailored to Blupie's exact runtime prompt layout (`GroundedFinancialContextBuilder.kt`).

## 1. Generate the Blupie Training Dataset (Local or Colab)

```bash
python training/generate_blupie_dataset.py --train-size 2200 --eval-size 220 --seed 42
```

Outputs:
- `training/data/train.jsonl` (2,200 examples)
- `training/data/eval.jsonl` (220 examples)

Covers: top category/spend breakdowns, exact category & merchant queries, month-over-month comparisons, paused savings, reflections/alternatives, pending items, follow-up turns, Blupie identity/small-talk, and empty-ledger cases.

## 2. Fine-Tune on a GPU (Google Colab T4 / L4 / A100)

1. Accept the Gemma 3 license on Hugging Face (`google/gemma-3-270m-it` or `google/gemma-3-1b-it`) and log in:
   ```bash
   pip install -r training/requirements.txt
   huggingface-cli login
   ```
2. Run LoRA SFT + merge:
   ```bash
   python training/finetune_gemma3_blupie.py \
     --model-id google/gemma-3-270m-it \
     --epochs 3 \
     --output-dir training/outputs/blupie-gemma3-270m
   ```
   On a T4 GPU, `gemma-3-270m-it` finishes in ~10–20 minutes and prints smoke-test answers for `"Where did I spent the most"`, `"Who are u?"`, and `"Sup?"`.

## 3. Export to `.litertlm` (Linux / Colab)

Install `ai-edge-torch` (from Google AI Edge) in your Linux/Colab environment and convert the merged Hugging Face directory:

```bash
pip install ai-edge-torch
python training/export_litertlm.py \
  --hf-model-dir training/outputs/blupie-gemma3-270m/merged_hf \
  --output-path training/outputs/blupie-gemma3-270m-it-int4.litertlm
```

Copy `blupie-gemma3-270m-it-int4.litertlm` to your phone's Downloads folder and select it inside **Ask Blupie** or **Settings → On-device AI**.
