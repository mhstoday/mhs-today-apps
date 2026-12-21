package app.mhstoday.phone.auth

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.mhstoday.common.Repo
import app.mhstoday.phone.MainActivity
import kotlinx.coroutines.launch

/**
 * Where Google's answer lands (https://mhstoday.com/auth/google/callback?…): the app finishes its own
 * sign-in. A sign-in the app didn't start (someone signing in on the site in Chrome) goes on to the browser.
 */
class SignInLinkActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent?.data
        if (link == null) { finish(); return }
        if (!GoogleSignIn.waiting(this)) {
            if (link.scheme == "https") GoogleSignIn.toBrowser(this, link) // (the app's own link has nowhere else to go)
            finish()
            return
        }
        Toast.makeText(this, "Signing in…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val message = try {
                val session = GoogleSignIn.finish(this@SignInLinkActivity, link)
                when (val r = Repo.get(this@SignInLinkActivity).link(session)) {
                    is Repo.LinkResult.Linked -> null.also { Toast.makeText(this@SignInLinkActivity, "Signed in as ${r.name}", Toast.LENGTH_LONG).show() }
                    is Repo.LinkResult.Failed -> r.message
                }
            } catch (e: Exception) {
                e.message ?: "Google sign-in didn't work. Try again."
            }
            if (message != null) Toast.makeText(this@SignInLinkActivity, message, Toast.LENGTH_LONG).show()
            startActivity(
                Intent(this@SignInLinkActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(MainActivity.EXTRA_SCREEN, if (message == null) MainActivity.TODAY else MainActivity.ACCOUNT),
            )
            finish()
        }
    }
}
