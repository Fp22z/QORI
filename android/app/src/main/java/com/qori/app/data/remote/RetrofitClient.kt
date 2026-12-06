package com.qori.app.data.remote

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object RetrofitClient {

    private const val BASE_URL = "http://10.0.2.2:8000/"

    private val cliente = OkHttpClient()
    private val retrofit = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(cliente)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val apiService: ApiService = retrofit.create(ApiService::class.java)

    fun apiPrivada(alExpirar: () -> Unit): ApiService =
        retrofit.crearApiPrivada(cliente, alExpirar)
}

internal fun Retrofit.crearApiPrivada(cliente: OkHttpClient, alExpirar: () -> Unit): ApiService {
    // Cada cliente privado conserva el callback de la sesión que inició la solicitud.
    val clientePrivado = cliente.newBuilder().apply {
        interceptors().add(0, Interceptor { cadena ->
            val respuesta = cadena.proceed(cadena.request())
            if (respuesta.code() == 401) alExpirar()
            respuesta
        })
    }.build()

    return newBuilder().client(clientePrivado).build().create(ApiService::class.java)
}
