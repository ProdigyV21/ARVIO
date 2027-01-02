package retrofit2.converter.gson
class GsonConverterFactory private constructor(val gson: com.google.gson.Gson) { companion object { fun create() = GsonConverterFactory(com.google.gson.Gson()); fun create(g: com.google.gson.Gson) = GsonConverterFactory(g) } }
