package io.github.scooper4711.scrollkeeper.library

/** Addresses that look like Paizo's in one way or another and aren't. Each platform reads them with its own code. */
val foreignAddresses: List<String> = listOf(
    "https://library.example", "https://paizo.com.example", "https://notpaizo.com", "https://example/paizo.com",
    "https://app.paizo.com@library.example", "https://library.example#.paizo.com",
    "https://user@app.paizo.com", "https://app.paizo.com:8443", "https://library.example?.paizo.com",
    "https://library.example\\.paizo.com"
)
