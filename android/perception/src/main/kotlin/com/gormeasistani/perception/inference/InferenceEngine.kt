package com.gormeasistani.perception.inference

import java.nio.ByteBuffer

/** Açık karar: LiteRT mi ONNX Runtime Mobile mi? Benchmark sonrası seçilecek (ADR yazılacak). */
interface InferenceEngine : AutoCloseable {
    /** Örn. "litert-gpu", "onnx-nnapi". Benchmark sonuçlarında bu ad kaydedilir. */
    val id: String

    suspend fun load(model: ModelSpec, delegate: Delegate = Delegate.AUTO)

    /** Senkron çalışır; çağıran taraf arka plan thread'inde çağırmalı. */
    fun run(inputs: Map<String, Tensor>): Map<String, Tensor>
}

enum class Delegate { AUTO, CPU, GPU, NPU }

enum class DType { FLOAT32, FLOAT16, INT8, UINT8 }

class Tensor(val shape: IntArray, val dtype: DType, val data: ByteBuffer)

/**
 * Model dosyasının tanımı. Ağırlıklar repoya commit'lenmez; `assetPath` veya indirilen
 * dosya yolu kullanılır.
 */
data class ModelSpec(
    val name: String,
    val version: String,
    val assetPath: String,
    val inputSize: Int,
    /** Bütünlük kontrolü: yanlış/bozuk model sessizce çalışmasın. */
    val sha256: String,
)
