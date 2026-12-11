package dev.colabnative.core.colabapi

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * colaboratory.googleapis.com v1beta。
 * 文档：https://colaboratory.googleapis.com/$discovery/OPENAPI3_0?version=v1beta
 */
interface ColabApi {

    @GET("v1beta/subscription")
    suspend fun getSubscription(): Subscription

    @GET("v1beta/runtimespecs")
    suspend fun listRuntimeSpecs(@Query("pageSize") pageSize: Int = 100): ListRuntimeSpecsResponse

    @GET("v1beta/runtimes")
    suspend fun listRuntimes(@Query("pageSize") pageSize: Int = 50): ListRuntimesResponse

    /** requestId 必须是客户端生成的 UUID，用于幂等重试。 */
    @POST("v1beta/runtimes")
    suspend fun createRuntime(
        @Query("requestId") requestId: String,
        @Body runtime: CreateRuntimeRequest,
    ): Operation

    @GET("v1beta/{name}")
    suspend fun getRuntime(@Path(value = "name", encoded = true) name: String): Runtime

    @DELETE("v1beta/{name}")
    suspend fun deleteRuntime(@Path(value = "name", encoded = true) name: String): Operation

    @GET("v1beta/{name}")
    suspend fun getOperation(@Path(value = "name", encoded = true) name: String): Operation
}
