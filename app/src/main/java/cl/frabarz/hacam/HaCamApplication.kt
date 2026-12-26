package cl.frabarz.hacam

import android.app.Application

class HaCamApplication : Application(), AppContainerProvider {
    override val container: AppContainer by lazy { DefaultAppContainer() }
}
