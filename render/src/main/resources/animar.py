"""Anima fotos con Wan 2.2 TI2V 5B: cada foto pasa a ser un plano vertical de 5 s.

Uso: python animar.py trabajos.json
trabajos.json: [{"imagen": "...", "texto": "...", "salida": "....mp4"}, ...]
Lo lanza tokimichi-render; el modelo va en HF_HOME. Necesita una gráfica de 16 GB.
"""
import gc
import json
import os
import sys
import time

import torch
from diffusers import WanImageToVideoPipeline, WanTransformer3DModel
from diffusers.utils import export_to_video
from PIL import Image, ImageOps
from torch.nn.attention import SDPBackend, sdpa_kernel

MODELO = "Wan-AI/Wan2.2-TI2V-5B-Diffusers"
W, H = 704, 1280
FOTOGRAMAS = 121  # 5 s a 24 fps
PASOS = 30
NEGATIVO = ("static, frozen, still image, slideshow, blurry, low quality, distorted faces, deformed people, "
            "extra limbs, melting, flicker, watermark, text overlay, subtitles, cartoon, hands, hand holding a phone, smartphone, phone screen, "
            "selfie stick, camera in frame")


def vertical(ruta: str) -> Image.Image:
    """Recorte vertical centrado de 704x1280, con la foto ya girada según su EXIF."""
    img = ImageOps.exif_transpose(Image.open(ruta)).convert("RGB")
    if img.width / img.height > W / H:
        ancho = round(img.height * W / H)
        x = (img.width - ancho) // 2
        img = img.crop((x, 0, x + ancho, img.height))
    else:
        alto = round(img.width * H / W)
        y = (img.height - alto) // 2
        img = img.crop((0, y, img.width, y + alto))
    return img.resize((W, H), Image.LANCZOS)


def main():
    trabajos = json.load(open(sys.argv[1], encoding="utf-8"))
    if not trabajos:
        return

    # Por fases para no llenar la RAM: primero los textos, se libera el codificador, luego el vídeo.
    t = time.time()
    textos = WanImageToVideoPipeline.from_pretrained(MODELO, transformer=None, vae=None, torch_dtype=torch.bfloat16)
    textos.text_encoder.to("cuda")
    embeds = []
    with torch.no_grad():
        for tr in trabajos:
            pos, neg = textos.encode_prompt(tr["texto"], NEGATIVO, do_classifier_free_guidance=True, device="cuda")
            embeds.append((pos.cpu(), neg.cpu()))
    del textos
    gc.collect()
    torch.cuda.empty_cache()

    # El transformador viene en fp32 (20 GB) y cargarlo tarda 9 min: la primera vez se guarda en bf16 al lado.
    ligero = os.path.join(os.environ.get("HF_HOME", "."), "wan22-ti2v-5b-transformer-bf16")
    extra = {}
    if os.path.isdir(ligero):
        extra["transformer"] = WanTransformer3DModel.from_pretrained(ligero, torch_dtype=torch.bfloat16)
    pipe = WanImageToVideoPipeline.from_pretrained(MODELO, text_encoder=None, tokenizer=None, torch_dtype=torch.bfloat16, **extra)
    if not extra:
        pipe.transformer.save_pretrained(ligero)
    # FP8 en memoria y atención de cuDNN: con 16 GB, sin esto la gráfica tira de la RAM y va 4 veces más lenta.
    pipe.transformer.enable_layerwise_casting(storage_dtype=torch.float8_e4m3fn, compute_dtype=torch.bfloat16)
    pipe.enable_model_cpu_offload()
    pipe.vae.enable_tiling()
    print(f"Animador listo en {time.time() - t:.0f} s", flush=True)

    for n, (tr, (pos, neg)) in enumerate(zip(trabajos, embeds), 1):
        t = time.time()
        with sdpa_kernel([SDPBackend.CUDNN_ATTENTION, SDPBackend.EFFICIENT_ATTENTION]):
            frames = pipe(
                image=vertical(tr["imagen"]), prompt_embeds=pos.to("cuda"), negative_prompt_embeds=neg.to("cuda"),
                height=H, width=W, num_frames=FOTOGRAMAS, num_inference_steps=PASOS, guidance_scale=5.0,
                generator=torch.Generator("cpu").manual_seed(7),
            ).frames[0]
        tmp = tr["salida"] + ".tmp.mp4"
        export_to_video(frames, tmp, fps=24)
        os.replace(tmp, tr["salida"])
        print(f"Foto {n}/{len(trabajos)} animada en {time.time() - t:.0f} s", flush=True)


if __name__ == "__main__":
    main()
