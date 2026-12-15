"""
Converts a merged Hugging Face Gemma 3 model into an INT4 `.litertlm` bundle for Android LiteRT-LM.
Requires `ai-edge-torch` / `litert-torch` installed in a Linux/Colab Python environment.

Usage:
    python training/export_litertlm.py \
        --hf-model-dir training/outputs/blupie-gemma3-270m/merged_hf \
        --output-path training/outputs/blupie-gemma3-270m-it-int4.litertlm
"""

from __future__ import annotations

import argparse
from pathlib import Path


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--hf-model-dir", required=True)
    parser.add_argument("--output-path", required=True)
    parser.add_argument("--quantize", default="dynamic_int8", choices=["dynamic_int8", "dynamic_int4_block32"])
    parser.add_argument("--kv-cache-max-len", type=int, default=768)
    parser.add_argument("--prefill-seq-len", type=int, default=384)
    args = parser.parse_args()

    # Import lazily so helpful instructions print if ai-edge-torch isn't installed locally
    from ai_edge_torch.generative.examples.gemma3 import gemma3
    from ai_edge_torch.generative.utilities import converter
    from ai_edge_torch.generative.utilities.export_config import ExportConfig
    from ai_edge_torch.generative.utilities.litertlm_builder import build_litertlm

    hf_dir = Path(args.hf_model_dir)
    out_file = Path(args.output_path)
    out_file.parent.mkdir(parents=True, exist_ok=True)
    tflite_path = out_file.with_suffix(".tflite")

    pytorch_model = gemma3.build_model_270m(str(hf_dir))
    export_config = ExportConfig(
        kvcache_layout=converter.KVLayout.TRANSPOSED,
        mask_as_input=True,
    )

    converter.convert_to_tflite(
        pytorch_model,
        output_path=str(tflite_path.parent),
        output_name_prefix=tflite_path.stem,
        prefill_seq_len=args.prefill_seq_len,
        kv_cache_max_len=args.kv_cache_max_len,
        quantize=args.quantize,
        export_config=export_config,
    )

    build_litertlm(
        tflite_model_path=str(tflite_path),
        tokenizer_model_path=str(hf_dir / "tokenizer.model"),
        output_path=str(out_file),
    )
    print(f"Exported LiteRT-LM bundle: {out_file}")


if __name__ == "__main__":
    main()
