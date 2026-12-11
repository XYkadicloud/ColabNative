package dev.colabnative.feature.notebook

import dev.colabnative.core.jupyter.NotebookCell
import dev.colabnative.core.jupyter.NotebookCodec
import dev.colabnative.core.jupyter.NotebookDocument

/**
 * 首页「示例」区的内置笔记本。网页版 Colab 的示例是托管在 colab.research.google.com 的只读
 * notebook，这里直接内置 nbformat JSON，点开即复制一份到本地库，离线也能看结构。
 */
data class SampleNotebook(
    val title: String,
    val subtitle: String,
    val fileName: String,
    val build: () -> String,
)

object SampleNotebooks {

    val all: List<SampleNotebook> = listOf(
        SampleNotebook(
            title = "线性回归 Demo",
            subtitle = "NumPy + Matplotlib · 表单参数 · 图表输出",
            fileName = "linear_regression.ipynb",
            build = ::linearRegression,
        ),
        SampleNotebook(
            title = "图像分类微调",
            subtitle = "PyTorch · 迁移学习 · 训练循环",
            fileName = "image_classification.ipynb",
            build = ::imageClassification,
        ),
        SampleNotebook(
            title = "文本生成",
            subtitle = "Transformers · 采样参数 · GPU",
            fileName = "text_generation.ipynb",
            build = ::textGeneration,
        ),
    )

    private fun doc(vararg cells: NotebookCell): String =
        NotebookCodec.serialize(NotebookDocument(cells = cells.toList()))

    private fun linearRegression(): String = doc(
        NotebookCell.markdown(
            """
            # 线性回归 Demo

            用最小二乘法拟合 ${'$'}y = wx + b${'$'}，并画出示意图。
            下面的代码单元包含 `#@param` 表单，修改参数后重新运行即可。
            """.trimIndent(),
        ),
        NotebookCell.code(
            """
            #@title 训练参数
            epochs = 60  #@param {type:"slider", min:10, max:300, step:10}
            learning_rate = 0.05  #@param {type:"number"}
            noise = 0.8  #@param {type:"slider", min:0, max:3, step:0.1}
            use_gpu = false  #@param {type:"boolean"}
            print(f"epochs={epochs}, lr={learning_rate}, noise={noise}, gpu={use_gpu}")
            """.trimIndent(),
        ),
        NotebookCell.code(
            """
            import numpy as np
            import matplotlib.pyplot as plt

            rng = np.random.default_rng(42)
            x = np.linspace(0, 10, 120)
            y = 2.4 * x + 1.2 + rng.normal(0, noise, x.size)

            w, b = 0.0, 0.0
            for _ in range(epochs):
                pred = w * x + b
                grad_w = -2 * np.mean(x * (y - pred))
                grad_b = -2 * np.mean(y - pred)
                w -= learning_rate * grad_w
                b -= learning_rate * grad_b

            print(f"拟合结果: y = {w:.3f}x + {b:.3f}")

            plt.figure(figsize=(5, 3), dpi=140)
            plt.scatter(x, y, s=8, alpha=.5, label="samples")
            plt.plot(x, w * x + b, color="crimson", label="fit")
            plt.legend(); plt.tight_layout(); plt.show()
            """.trimIndent(),
        ),
        NotebookCell.markdown(
            """
            **下一步**：把 `epochs` 拉到 300，观察拟合直线是否更贴近数据。
            """.trimIndent(),
        ),
    )

    private fun imageClassification(): String = doc(
        NotebookCell.markdown(
            """
            # 图像分类微调

            以 ResNet18 为例，在自定义数据集上做迁移学习。记得先在「算力」页申请 GPU 运行时。
            """.trimIndent(),
        ),
        NotebookCell.code(
            """
            #@title 训练配置
            batch_size = 32  #@param [16, 32, 64, 128]
            lr = 0.0003  #@param {type:"number"}
            freeze_backbone = true  #@param {type:"boolean"}
            epochs = 5  #@param {type:"slider", min:1, max:30, step:1}
            """.trimIndent(),
        ),
        NotebookCell.code(
            """
            import torch
            from torch import nn
            from torchvision import models, transforms

            device = "cuda" if torch.cuda.is_available() else "cpu"
            model = models.resnet18(weights="IMAGENET1K_V1")
            if freeze_backbone:
                for p in model.parameters():
                    p.requires_grad = False
            model.fc = nn.Linear(model.fc.in_features, 10)
            model.to(device)
            print("device:", device, "| params:", sum(p.numel() for p in model.parameters()))
            """.trimIndent(),
        ),
        NotebookCell.code(
            """
            train_tf = transforms.Compose([
                transforms.Resize(256),
                transforms.CenterCrop(224),
                transforms.ToTensor(),
            ])
            optimizer = torch.optim.AdamW(model.fc.parameters(), lr=lr)
            criterion = nn.CrossEntropyLoss()
            print("准备就绪，接上自己的 DataLoader 即可开始训练")
            """.trimIndent(),
        ),
    )

    private fun textGeneration(): String = doc(
        NotebookCell.markdown(
            """
            # 文本生成

            用 `transformers` 加载小模型做采样生成，体验 temperature / top-p 对结果的影响。
            """.trimIndent(),
        ),
        NotebookCell.code(
            """
            #@title 采样参数
            prompt = "在遥远的星球上，"  #@param {type:"string"}
            temperature = 0.8  #@param {type:"slider", min:0.1, max:1.5, step:0.1}
            top_p = 0.95  #@param {type:"slider", min:0.1, max:1, step:0.05}
            max_new_tokens = 80  #@param {type:"integer"}
            """.trimIndent(),
        ),
        NotebookCell.code(
            """
            from transformers import pipeline

            generator = pipeline("text-generation", model="uer/gpt2-chinese-cluecorpussmall")
            out = generator(
                prompt,
                temperature=temperature,
                top_p=top_p,
                max_new_tokens=max_new_tokens,
                do_sample=True,
            )
            print(out[0]["generated_text"])
            """.trimIndent(),
        ),
    )
}
