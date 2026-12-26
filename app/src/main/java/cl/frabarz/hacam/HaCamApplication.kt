package cl.frabarz.hacam

import android.app.Application
import cl.frabarz.hacam.di.AppContainer
import cl.frabarz.hacam.di.AppContainerProvider
import cl.frabarz.hacam.di.DefaultAppContainer

class HaCamApplication : Application(), AppContainerProvider {
    override val container: AppContainer by lazy { DefaultAppContainer(this) }
}
