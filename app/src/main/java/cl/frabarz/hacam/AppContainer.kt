package cl.frabarz.hacam

interface AppContainer

interface AppContainerProvider {
    val container: AppContainer
}

class DefaultAppContainer : AppContainer
