package com.nxd1frnt.clockdesk2.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.BuildConfig
import com.nxd1frnt.clockdesk2.R

class AboutFragment : Fragment() {

    private var devTapCount = 0
    private var lastDevTapTimeMs = 0L
    private var devToast: Toast? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_about, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Ensure pattern is clipped to card corners
        view.findViewById<MaterialCardView>(R.id.about_identity_card)?.clipToOutline = true

        val versionName = BuildConfig.VERSION_NAME
        val versionCode = BuildConfig.VERSION_CODE

        // Version text in header card
        val versionBadge = view.findViewById<TextView>(R.id.about_version)
        versionBadge.text = getString(R.string.about_version_format, versionName)

        // 7-tap unlock for Developer Options on header card / version badge
        val unlockListener = View.OnClickListener {
            val prefs = requireContext().getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("developer_options_unlocked", false)) {
                devToast?.cancel()
                devToast = Toast.makeText(requireContext(), R.string.dev_options_already_unlocked, Toast.LENGTH_SHORT)
                devToast?.show()
                return@OnClickListener
            }
            val now = System.currentTimeMillis()
            if (now - lastDevTapTimeMs > 2000L) {
                devTapCount = 0
            }
            lastDevTapTimeMs = now
            devTapCount++
            val remaining = 7 - devTapCount
            if (remaining <= 0) {
                devTapCount = 0
                prefs.edit().putBoolean("developer_options_unlocked", true).apply()
                devToast?.cancel()
                devToast = Toast.makeText(requireContext(), R.string.dev_options_unlocked, Toast.LENGTH_SHORT)
                devToast?.show()
                (activity as? SettingsActivity)?.refreshCategories()
            } else if (devTapCount >= 3) {
                devToast?.cancel()
                devToast = Toast.makeText(
                    requireContext(),
                    getString(R.string.dev_options_steps_remaining, remaining),
                    Toast.LENGTH_SHORT
                )
                devToast?.show()
            }
        }
        view.findViewById<View>(R.id.about_identity_card)?.setOnClickListener(unlockListener)
        versionBadge.setOnClickListener(unlockListener)

        // Version text in info row
        view.findViewById<TextView>(R.id.about_version_value).text =
            getString(R.string.about_version_code_format, versionName, versionCode)

        // Footer
        view.findViewById<TextView>(R.id.about_footer).text =
            getString(R.string.about_footer, versionName)

        // Version row tappable to view changelog history
        view.findViewById<View>(R.id.about_row_version)?.setOnClickListener {
            com.nxd1frnt.clockdesk2.utils.UpdateManager.openChangelogHistory(requireContext())
        }

        // GitHub button
        view.findViewById<MaterialButton>(R.id.about_btn_github).setOnClickListener {
            openUrl(getString(R.string.about_github_url))
        }

        // License button
        view.findViewById<MaterialButton>(R.id.about_btn_license).setOnClickListener {
            openUrl(getString(R.string.about_license_url))
        }

        // Source row tappable
        view.findViewById<View>(R.id.about_row_source).setOnClickListener {
            openUrl(getString(R.string.about_github_url))
        }

        // License row tappable
        view.findViewById<View>(R.id.about_row_license).setOnClickListener {
            openUrl(getString(R.string.about_license_url))
        }

        // KDE Connect credits row tappable
        view.findViewById<View>(R.id.about_row_kde_connect)?.setOnClickListener {
            openUrl(getString(R.string.about_kde_connect_url))
        }
    }

    private fun openUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
}
