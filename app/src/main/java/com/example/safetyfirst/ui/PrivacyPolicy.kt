package com.example.safetyfirst.ui

val PRIVACY_POLICY = """
Safety First : Privacy Policy

1. Introduction
Safety First is a free mobile security app that blocks known malicious and suspicious websites. All filtering happens on your device. There is no Safety First server, and your traffic is never sent to us.

2. How It Works
Safety First uses Android's VPN feature to see DNS lookups (the website names your apps ask for). Only DNS lookups pass through the app; all other traffic goes directly to the internet. Each lookup is checked against public threat lists stored on your phone and an on-device AI model. Allowed lookups are forwarded to your network's normal DNS resolver.

3. Information Stored on Your Device
- Blocked or flagged domains, with the time and the reason
- Daily counts of safe lookups (not the sites themselves)
- Your settings and allowed sites
This stays on your device, is deleted after 30 days, and can be cleared at any time in Settings.

4. Information We Do Not Collect
We do not collect, store, or transmit your browsing history, page content, messages, files, passwords, or any personal information. There are no accounts and no analytics.

5. Network Connections the App Makes
- Downloading threat lists directly from their publishers (HaGeZi, Phishing Army, OpenPhish). These publishers can see your IP address, as with any download.
- Forwarding DNS lookups to your network's DNS resolver (or Quad9 if none is available).

Terms of Service

1. Acceptance of Terms
By installing or using Safety First, you agree to these terms.

2. Description of Service
Safety First provides domain-level threat detection using public threat intelligence lists and an on-device AI model.

3. Security Limitations
Safety First provides best-effort protection only. It cannot see full web addresses or page content, may miss new threats, and may occasionally flag a safe site. Apps using their own encrypted DNS, or Android's Private DNS set to a specific provider, bypass the filter.

4. Third-Party Lists
Threat lists are provided by their publishers under their own licenses (HaGeZi: GPL-3.0; Phishing Army: CC BY-NC 4.0; OpenPhish: community feed terms).

5. Disclaimer
Safety First is provided 'as is' without guarantees of complete security.

6. Contact Information
[Safety First Team / CSUSB]
[Jennifer.Jin@csusb.edu]
""".trim()
