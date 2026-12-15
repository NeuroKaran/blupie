"""
LoRA SFT fine-tuning script for Gemma 3 (270M-IT or 1B-IT) on Blupie's grounded ledger QA dataset.
Run on a CUDA GPU (e.g. Google Colab T4 / L4 / A100):

    python training/finetune_gemma3_blupie.py \
        --model-id google/gemma-3-270m-it \
        --output-dir training/outputs/blupie-gemma3-270m
"""

from __future__ import annotations

import argparse
from pathlib import Path

import torch
from datasets import load_dataset
from peft import LoraConfig
from transformers import AutoModelForCausalLM, AutoTokenizer
from trl import SFTConfig, SFTTrainer


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--model-id", default="google/gemma-3-270m-it")
    parser.add_argument("--train-file", default="training/data/train.jsonl")
    parser.add_argument("--eval-file", default="training/data/eval.jsonl")
    parser.add_argument("--output-dir", default="training/outputs/blupie-gemma3-270m")
    parser.add_argument("--epochs", type=int, default=3)
    parser.add_argument("--batch-size", type=int, default=4)
    parser.add_argument("--grad-accum", type=int, default=4)
    parser.add_argument("--lr", type=float, default=2e-4)
    parser.add_argument("--max-seq-len", type=int, default=512)
    args = parser.parse_args()

    out_dir = Path(args.output_dir)
    adapter_dir = out_dir / "lora_adapter"
    merged_dir = out_dir / "merged_hf"

    dtype = torch.bfloat16 if torch.cuda.is_available() and torch.cuda.is_bf16_supported() else torch.float16

    tokenizer = AutoTokenizer.from_pretrained(args.model_id)
    if tokenizer.pad_token is None:
        tokenizer.pad_token = tokenizer.eos_token

    model = AutoModelForCausalLM.from_pretrained(
        args.model_id,
        torch_dtype=dtype,
        device_map="auto",
        attn_implementation="eager",  # Recommended for Gemma 3 training stability
    )

    dataset = load_dataset(
        "json",
        data_files={"train": args.train_file, "eval": args.eval_file},
    )

    lora_config = LoraConfig(
        r=16,
        lora_alpha=32,
        lora_dropout=0.05,
        bias="none",
        task_type="CAUSAL_LM",
        target_modules=[
            "q_proj",
            "k_proj",
            "v_proj",
            "o_proj",
            "gate_proj",
            "up_proj",
            "down_proj",
        ],
    )

    training_args = SFTConfig(
        output_dir=str(adapter_dir),
        num_train_epochs=args.epochs,
        per_device_train_batch_size=args.batch_size,
        per_device_eval_batch_size=args.batch_size,
        gradient_accumulation_steps=args.grad_accum,
        learning_rate=args.lr,
        lr_scheduler_type="cosine",
        warmup_steps=20,
        logging_steps=20,
        eval_strategy="steps",
        eval_steps=100,
        save_strategy="steps",
        save_steps=100,
        save_total_limit=2,
        load_best_model_at_end=True,
        bf16=(dtype == torch.bfloat16),
        fp16=(dtype == torch.float16),
        max_length=args.max_seq_len,
        packing=False,
        report_to="none",
    )

    trainer = SFTTrainer(
        model=model,
        args=training_args,
        train_dataset=dataset["train"],
        eval_dataset=dataset["eval"],
        processing_class=tokenizer,
        peft_config=lora_config,
    )

    trainer.train()
    trainer.save_model(str(adapter_dir))

    # Merge LoRA weights into base model for LiteRT-LM conversion
    merged = trainer.model.merge_and_unload()
    merged_dir.mkdir(parents=True, exist_ok=True)
    merged.save_pretrained(str(merged_dir), safe_serialization=True)
    tokenizer.save_pretrained(str(merged_dir))
    print(f"Saved merged HF model to {merged_dir}")

    # Quick sanity check on the exact failing screenshot prompts
    smoke_facts = (
        "Period: Dec 2026\n"
        "Confirmed spend: ₹3,655 (18 spends, avg ₹203)\n"
        "Categories (Dec 2026): Food ₹1,950 (53%, 10), Travel ₹1,050 (29%, 5), Shopping ₹655 (18%, 3)\n"
        "Paused: ₹400 saved in Dec 2026 (2) · ₹900 lifetime (4)\n"
        "Spent on: Me ₹2,034, Friends ₹1,621\n"
        "Relevant entries (3):\n"
        "- 14 Dec | Food | ₹450 | Zomato dinner (for:Me, to:Zomato)\n"
        "- 12 Dec | Travel | ₹350 | Uber ride (for:Me, to:Uber)\n"
        "- 10 Dec | Shopping | ₹655 | Running socks (for:Me, to:Amazon)"
    )
    for question in [
        "Where did I spent the most",
        "Can u be precise and tell me properly where did I spent?",
        "Who are u?",
        "Sup?",
    ]:
        messages = [
            {
                "role": "system",
                "content": (
                    "You are Blupie, a concise offline spending assistant.\n"
                    "Answer the user's question directly in 1-3 short sentences using only the ₹ numbers "
                    "in the provided data. Never invent transactions or totals."
                ),
            },
            {
                "role": "user",
                "content": f"My spending data:\n{smoke_facts}\n\n{question}",
            },
        ]
        prompt_text = tokenizer.apply_chat_template(
            messages,
            tokenize=False,
            add_generation_prompt=True,
        )
        inputs = tokenizer(prompt_text, return_tensors="pt").to(merged.device)
        with torch.no_grad():
            out = merged.generate(
                **inputs,
                max_new_tokens=100,
                do_sample=False,
                repetition_penalty=1.12,
            )
        reply = tokenizer.decode(out[0][inputs["input_ids"].shape[1]:], skip_special_tokens=True)
        print(f"\nQ: {question}\nA: {reply.strip()}")


if __name__ == "__main__":
    main()
