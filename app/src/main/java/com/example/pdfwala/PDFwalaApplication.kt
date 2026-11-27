package com.example.pdfwala

import android.app.Application
import com.example.pdfwala.di.AppContainer
import com.example.pdfwala.di.DefaultAppContainer

class PDFwalaApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}
