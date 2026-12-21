package com.omnidroid.ext.feature.savesync

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.omnidroid.ext.R
import com.omnidroid.lib.android.AppLanguage
import timber.log.Timber

class ActivateGoogleDriveActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.attachTo(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val apiAvailability = GoogleApiAvailability.getInstance()
        val errorCode = apiAvailability.isGooglePlayServicesAvailable(this)
        if (errorCode == ConnectionResult.SUCCESS) {
            authenticateGoogle()
        } else {
            Toast.makeText(this, R.string.gdrive_missing_play_services, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_GOOGLE_SIGN_IN) {
            val completedTask = GoogleSignIn.getSignedInAccountFromIntent(data)
            try {
                val account = completedTask.getResult(ApiException::class.java)
                Toast.makeText(
                    this,
                    getString(R.string.gdrive_sign_in_success, account?.email),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (e: ApiException) {
                val message = getString(R.string.gdrive_sign_in_failed, e.message, e.statusCode.toString())
                Timber.e(e, message)
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }

    private fun authenticateGoogle() {
        val lastSignedInAccount = GoogleSignIn.getLastSignedInAccount(this)
        val scope = Scope(GoogleDriveCloudSaveProvider.DRIVE_APPDATA_SCOPE)
        if (GoogleSignIn.hasPermissions(lastSignedInAccount, scope)) {
            finish()
            return
        }
        startActivityForResult(googleSignInClient().signInIntent, REQUEST_GOOGLE_SIGN_IN)
    }

    private fun googleSignInClient(): GoogleSignInClient {
        val signInOptions =
            GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestId()
                .requestEmail()
                .requestScopes(Scope(GoogleDriveCloudSaveProvider.DRIVE_APPDATA_SCOPE))
                .build()
        return GoogleSignIn.getClient(this, signInOptions)
    }

    companion object {
        const val REQUEST_GOOGLE_SIGN_IN = 45
    }
}
