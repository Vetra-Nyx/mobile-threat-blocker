# Safety First Mobile Threat Blocker:
Senior Capstone Project | Mobile Cybersecurity Application
The Safety First Mobile Threat Blocker is a cybersecurity-focused mobile application designed to prevent users from accessing known malicious websites. The application leverages threat intelligence feeds to identify domains associated with phishing, malware distribution, and other cyber threats before a connection is established.
This project was developed as a collaborative university capstone project with the help of Brian Mendoza, Alejandro Alvarez, Tony Ywakim, 
Alexander Esqueda, Angel Ramirez, Eli Stafford and Melissa Agredano. 

## Problem Statement:
Mobile users are frequently exposed to phishing websites, malware-hosting domains, and other malicious online content. Traditional browser protections may not always identify emerging threats in real time.
Safety First was developed to provide proactive protection by leveraging threat intelligence feeds to identify and block known malicious domains before users establish a connection.

## Features:
- Real-time malicious domain blocking, entirely on the device
- Free, auto-updating threat intelligence feeds (checked every 1–24 hours; downloaded only when a new version is published)
- On-device AI that flags brand-new threats that aren't on any list yet
- No server, no account, no cost to run
- Threat alerts with one-tap "trust this site"
- Security event log with plain-language warning signs
- Weekly security reports
- Configurable protection settings

## Technologies Used:
- Android Studio, Kotlin, Jetpack Compose
- Android VpnService (local, DNS-only)
- WorkManager (background feed updates and weekly reports)
- SQLite (on-device event log)
- Python + scikit-learn (training the on-device model)
- Public Suffix List
- Threat intelligence feeds: HaGeZi TIF, Phishing Army, OpenPhish
- GitHub

## Security Considerations:
The application was designed to address:
- Phishing attacks
- Malware delivery websites
- Known malicious domains
- Unsafe browsing destinations

## Limitations:
- Sees domain names only (DNS), not full URLs or page content
- The AI only looks at the domain name, so it misses threats on normal-looking domains; the feeds cover many of those
- Apps that use their own encrypted DNS, or Android's Private DNS set to a specific hostname, bypass the filter (the app warns about the second case)
- Depends on the quality and freshness of the public threat feeds

## Security Capabilities:
The application:
- Filters every DNS lookup on the device through a local VPN
- Checks domains (and their parent domains) against ~430,000 known-bad domains from free feeds
- Scores unknown domains with an on-device machine-learning model
- Categorizes threats as High (blocked), Medium (flagged) and Low (safe) risk
- Generates real-time threat alerts
- Logs security events for user review (kept on-device for 30 days)
- Produces weekly security summaries
- Reports VPN connection status

## How It Works (v2: on-device redesign)

Version 1 sent all of the phone's traffic to a gateway server in the cloud and checked domains against a one-time CSV export from URLhaus. That had three problems: the server cost money, the list never updated (and URLhaus has since retired that export), and the app's statistics screens called an endpoint that didn't exist. Version 2 moves everything onto the phone.

```
 app asks "where is evil.com?"
        │  (Android sends DNS to the VPN's DNS server, 10.111.222.2)
        ▼
 SafetyFirstVpnService ── only DNS is routed here; all other traffic goes direct
        │
        ▼
 ThreatEngine
   1. your allowlist          → allow
   2. threat feeds (+parents) → BLOCK   (answer "no such domain")
   3. on-device AI model      → flag or block high-risk
        │
        ├── allowed → forwarded to the network's normal DNS resolver
        └── result  → live dashboard, SQLite threat log, notification
```

**Threat feeds** (`feeds/`): FeedUpdateWorker runs on a schedule (default every 6 hours). Each check is a conditional HTTP request (ETag / If-Modified-Since). If the publisher hasn't released anything new, the server replies `304 Not Modified` and nothing is downloaded. Each feed is stored as a sorted array of 64-bit hashes (about 8 bytes per domain) and searched with binary search.

**On-device AI** (`threat/DomainModel.kt`, `ml/`): a logistic-regression model over hashed character n-grams of the registrable domain (`example.co.uk`, not `cdn.a.example.co.uk`). It was trained on about 340k malicious domains from the feeds and the Tranco top 1M as the benign set. On held-out data it catches about 51% of unlisted malicious domains while flagging 1% of unpopular safe sites, and auto-blocks about 23% at a 0.1% false-alarm rate (AUC 0.90; see `ml/metrics.json`). The top 20k sites are never flagged. Retrain with:

```
python -m venv .venv && .venv/Scripts/pip install numpy scipy scikit-learn
.venv/Scripts/python ml/train.py
```

`DomainModelParityTest` checks that Kotlin and Python produce identical features and scores.

## Building

Open the project in Android Studio, or run `./gradlew assembleDebug`. Unit tests: `./gradlew testDebugUnitTest`.

## My Contributions:
Served as a project co-lead and cybersecurity-focused developer throughout the project lifecycle.
### Security Feature Development
Personally implemented:
- Live threat alert generation
- Threat severity classification
- Threat Summary dashboard
- Security event logging interface
- Weekly security reporting system
- VPN connection status notifications
- User-controlled analytics preferences

Documentation & Project Management:
- Authored the Software Quality Assurance Plan (SQAP)
- Authored the Software Quality Management Plan (SQMP)
- Authored the Software Requirements Specification (SRS)
- Authored Maintenance Manual Version 1
- Authored Maintenance Manual Version 2
- Developed project presentation materials
- Coordinated team collaboration and milestone tracking
- Helped align engineering efforts with project deadlines

## Key Security Features:
- Live Threat Alerts: Users receive real-time notifications when potentially malicious domains are detected. 
- Threat Classification: Security events are categorized into High, Medium, and Low risk levels to improve user awareness.
- Security Event Logging: The application maintains a log of analyzed DNS and SNI requests, allowing users to review network activity.
- Weekly Security Reports: Users may opt into analytics collection and receive periodic summaries of detected activity and overall security posture.
- VPN Health Monitoring: The application provides status updates regarding VPN connectivity and backend communication health.


## Screenshots: 
### Safety First Disabled (Dashboard)
![Weekly Security Report](images/safety.first.home.disabled.png)

### Safety First Enabled (Dashboard)
![Threat Summary](images/safety.first.home.png)

### Detected Threats Screen 
![Weekly Security Report](images/detected.threats.screen.png)

### Daily Threats Summary 
![Threat Summary](images/threats.summary.png)

### Settings Screen
![Threat Summary](images/settings.screen.png)

### Weekly Security Report
![Weekly Security Report](images/weekly.security.report.png)

