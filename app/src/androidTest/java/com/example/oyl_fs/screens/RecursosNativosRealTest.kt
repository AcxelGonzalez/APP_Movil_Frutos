package com.example.oyl_fs.screens

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.oyl_fs.network.RetrofitClient
import com.example.oyl_fs.repository.ProductoRemoteRepository
import com.example.oyl_fs.repository.SesionRemotaRepository
import com.example.oyl_fs.ui.theme.OYL_FSTheme
import com.example.oyl_fs.util.CargadorImagenProducto
import com.example.oyl_fs.util.SesionDispositivoProtegida
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

/** Opt-in y con intervención humana. Solo la variante QA y un producto QA ya identificado. */
class RecursosNativosRealTest {
    @get:Rule val compose = createComposeRule()
    private val contexto = ApplicationProvider.getApplicationContext<Context>()
    private val args get() = InstrumentationRegistry.getArguments()

    private fun habilitar(): Int {
        assumeTrue(args.getString("recursosNativosReales") == "true")
        require(contexto.packageName.endsWith(".qa")) { "Usar la variante QA aislada" }
        return requireNotNull(args.getString("qaFotoProductoId")?.toIntOrNull()).also { require(it > 0) }
    }
    private fun paso(nombre: String) = InstrumentationRegistry.getInstrumentation().sendStatus(2,
        Bundle().apply { putString("stream", "\nOYL_QA_NATIVE $nombre\n") })

    private fun guardarYComprobar(id: Int, uri: String) = runBlocking {
        val repo = ProductoRemoteRepository(contexto)
        val previo = repo.listar().single { it.id == id }
        require(previo.codigo == requireNotNull(args.getString("qaId")).uppercase() + "-E")
        val actualizado = repo.actualizar(previo.copy(imagenUri = uri))
        assertNotEquals(previo.imagenUri, actualizado.imagenUri)
        assertEquals(previo.stock, actualizado.stock)
        val foto = requireNotNull(CargadorImagenProducto.cargar(contexto, requireNotNull(actualizado.imagenUri)))
        assertTrue(foto.width > 0 && foto.height > 0)
        foto.recycle()
        assertEquals(previo.stock, RetrofitClient.productos.obtener(id.toLong()).stock)
    }
    private fun autenticar() = runBlocking {
        SesionRemotaRepository.iniciarSesion("admin", "admin").getOrThrow()
    }

    @Test fun fotoDeCamaraRealSePublicaSinAlterarStock() {
        val id = habilitar()
        SesionDispositivoProtegida(contexto).use {
            autenticar()
            val uri = AtomicReference<String?>(null)
            val error = AtomicReference<String?>(null)
            compose.setContent { OYL_FSTheme {
                CapturarFotoProducto(enabled = true, onFoto = { uri.set(it) }, onError = { error.set(it) })
            } }
            compose.onNodeWithText("Tomar foto").performClick()
            paso("CAMARA_ABIERTA_FOTOGRAFIAR_SOLO_QR_Y_ACEPTAR")
            compose.waitUntil(180_000) { uri.get() != null || error.get() != null }
            assertNull(error.get())
            guardarYComprobar(id, requireNotNull(uri.get()))
            paso("FOTO_CAMARA_REAL_PUBLICADA_Y_STOCK_CONSERVADO")
        }
    }

    @Test fun imagenDeSelectorRealSePublicaSinAlterarStock() {
        val id = habilitar()
        SesionDispositivoProtegida(contexto).use {
            autenticar()
            val uri = AtomicReference<String?>(null)
            compose.setContent { OYL_FSTheme {
                val seleccionar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
                    it?.let { elegida -> uri.set(elegida.toString()) }
                }
                OutlinedButton(onClick = { seleccionar.launch(arrayOf("image/*")) }) { Text("Seleccionar imagen QA") }
            } }
            compose.onNodeWithText("Seleccionar imagen QA").performClick()
            paso("SELECTOR_ABIERTO_ELEGIR_OYL_QA_IMAGEN_EN_DESCARGAS")
            compose.waitUntil(180_000) { uri.get() != null }
            guardarYComprobar(id, requireNotNull(uri.get()))
            paso("IMAGEN_GALERIA_REAL_PUBLICADA_Y_STOCK_CONSERVADO")
        }
    }

}

/** Lectura remota sin Espresso: no abre cámara ni requiere inyección de eventos. */
class FotoRemotaSegundoAndroidTest {
    @Test fun otroAndroidDescargaLaFotoPublicadaSinAlterarStock() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("recursosNativosReales") == "true")
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        require(contexto.packageName.endsWith(".qa"))
        val id = requireNotNull(args.getString("qaFotoProductoId")?.toIntOrNull())
        require(id > 0)
        SesionDispositivoProtegida(contexto).use {
            runBlocking {
                SesionRemotaRepository.iniciarSesion("admin", "admin").getOrThrow()
                val producto = ProductoRemoteRepository(contexto).listar().single { it.id == id }
                require(producto.codigo == requireNotNull(args.getString("qaId")).uppercase() + "-E")
                val imagen = requireNotNull(CargadorImagenProducto.cargar(contexto, requireNotNull(producto.imagenUri)))
                assertTrue(imagen.width > 0 && imagen.height > 0)
                imagen.recycle()
                assertEquals(producto.stock, RetrofitClient.productos.obtener(id.toLong()).stock)
            }
            InstrumentationRegistry.getInstrumentation().sendStatus(2,
                Bundle().apply { putString("stream", "\nSEGUNDO_ANDROID_DESCARGA_FOTO_REMOTA_Y_STOCK_CONSERVADO\n") })
        }
    }
}
