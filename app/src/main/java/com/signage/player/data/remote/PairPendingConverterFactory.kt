package com.signage.player.data.remote

import com.signage.player.generated.model.PairDevicePendingResponseDto
import com.signage.player.generated.model.PairDeviceResponseDto
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody
import retrofit2.Converter
import retrofit2.Retrofit
import java.lang.reflect.Type

/**
 * Handles the OpenAPI contract where `POST /api/v1/devices/pair` returns:
 * - `200 OK` with [PairDeviceResponseDto] (`status == "PAIRED"`)
 * - `202 Accepted` with [PairDevicePendingResponseDto] (`status == "PENDING"`, null fields)
 *
 * Because Retrofit treats HTTP 202 as 2xx success, it invokes the PairDeviceResponseDto converter;
 * this factory intercepts `PENDING` payloads cleanly so `Response.code() == 202` returns `null` body
 * without throwing a serialization exception.
 */
class PairPendingConverterFactory(
    private val json: Json,
    private val delegateFactory: Converter.Factory,
) : Converter.Factory() {

    override fun responseBodyConverter(
        type: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): Converter<ResponseBody, *>? {
        val delegate = delegateFactory.responseBodyConverter(type, annotations, retrofit)
        if (type != PairDeviceResponseDto::class.java) {
            return delegate
        }

        return Converter<ResponseBody, Any?> { body ->
            val raw = body.string()
            val pending = runCatching {
                json.decodeFromString(PairDevicePendingResponseDto.serializer(), raw)
            }.getOrNull()

            if (pending?.status == PairDevicePendingResponseDto.Status.PENDING) {
                return@Converter null
            }
            json.decodeFromString(PairDeviceResponseDto.serializer(), raw)
        }
    }

    override fun requestBodyConverter(
        type: Type,
        parameterAnnotations: Array<out Annotation>,
        methodAnnotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): Converter<*, okhttp3.RequestBody>? =
        delegateFactory.requestBodyConverter(type, parameterAnnotations, methodAnnotations, retrofit)
}

