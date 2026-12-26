//! Which saved logins belong to a web page. The same rules as the desktop's `src/lib/publicSuffix.ts`; both are tested
//! against `src/lib/siteMatchCases.json`.

mod psl_data;

use psl_data::{EXCEPTION, EXTRA, SECOND_LEVEL, WILDCARD};

/// Lowercase, no trailing dot, no port, no IPv6 brackets.
fn normalize(host: &str) -> String {
    let mut h = host.trim().to_lowercase();
    if let Some(rest) = h.strip_prefix('[') {
        return rest.split(']').next().unwrap_or("").to_string();
    }
    // A single colon means host:port (more than one colon is a bare IPv6 address).
    if h.matches(':').count() == 1 {
        h.truncate(h.find(':').unwrap_or(h.len()));
    }
    h.trim_end_matches('.').to_string()
}

fn is_ip(h: &str) -> bool {
    let parts: Vec<&str> = h.split('.').collect();
    h.contains(':') || (parts.len() == 4 && parts.iter().all(|p| (1..=3).contains(&p.len()) && p.bytes().all(|b| b.is_ascii_digit())))
}

fn is_localhost(h: &str) -> bool {
    h == "localhost" || h.ends_with(".localhost")
}

/// Is this exact name a rule of the table (or the default single-label rule)?
fn is_rule(name: &str) -> bool {
    if name.is_empty() || EXCEPTION.contains(&name) {
        return false;
    }
    let Some((first, rest)) = name.split_once('.') else { return true };
    EXTRA.contains(&name)
        || WILDCARD.contains(&rest)
        || SECOND_LEVEL.iter().any(|(tld, list)| *tld == rest && list.split(' ').any(|l| l == first))
}

/// The public suffix of a normalised name that is not an IP address. Longest rule wins.
fn public_suffix(h: &str) -> &str {
    let mut rest = h;
    loop {
        // An exception rule makes its parent the suffix.
        if EXCEPTION.contains(&rest) {
            return rest.split_once('.').map_or(rest, |(_, parent)| parent);
        }
        if is_rule(rest) {
            return rest;
        }
        match rest.split_once('.') {
            Some((_, parent)) => rest = parent,
            None => return rest,
        }
    }
}

/// Does a page on `page` belong to a login saved for `saved` (both host names)? Ports are ignored.
/// The exact host matches; IP addresses and `localhost` match only exactly; a subdomain of the saved host matches only
/// when the saved host is not itself a public suffix.
fn site_matches(page: &str, saved: &str) -> bool {
    let (p, s) = (normalize(page), normalize(saved));
    if p.is_empty() || s.is_empty() {
        return false;
    }
    if p == s {
        return true;
    }
    if [&p, &s].iter().any(|h| is_ip(h) || is_localhost(h)) || public_suffix(&s) == s {
        return false;
    }
    p.ends_with(&format!(".{s}"))
}

/// The host of a website address as a browser reads it ("" when it has none), as the desktop's `hostOf`.
fn host_of_url(url: &str) -> String {
    let t = url.trim();
    if t.is_empty() {
        return String::new();
    }
    let has_scheme = t.split_once("://").is_some_and(|(s, _)| !s.is_empty() && s.bytes().all(|b| b.is_ascii_alphabetic()));
    let full = if has_scheme { t.to_string() } else { format!("https://{t}") };
    url::Url::parse(&full).ok().and_then(|u| u.host_str().map(str::to_lowercase)).unwrap_or_default()
}

/// The page a browser says it is on. It must be a bare host name: anything that could make it read as another is refused.
pub struct Page(String);

impl Page {
    pub fn new(web_domain: &str) -> Option<Page> {
        if web_domain.len() > 255 || web_domain.contains(['/', '\\', '@', '?', '#', '%']) || web_domain.chars().any(|c| c.is_whitespace() || c.is_control()) {
            return None;
        }
        Some(host_of_url(&format!("https://{web_domain}"))).filter(|h| !h.is_empty()).map(Page)
    }

    /// Whether a login saved with this website address belongs to the page.
    pub fn matches(&self, saved_url: &str) -> bool {
        site_matches(&self.0, &host_of_url(saved_url))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn matches_as_the_desktop_does() {
        let cases: Vec<(String, String, bool)> = serde_json::from_str(include_str!("../../../../src/lib/siteMatchCases.json")).unwrap();
        for (page, saved, expected) in cases {
            assert_eq!(Page::new(&page).is_some_and(|p| p.matches(&saved)), expected, "page {page}, saved {saved}");
        }
    }

    #[test]
    fn a_web_domain_that_is_not_a_bare_host_is_refused() {
        for bad in ["", "example.com/x", "evil.com@example.com", "example.com?", "exa mple.com", "example.com#a", "%65xample.com"] {
            assert!(Page::new(bad).is_none(), "{bad}");
        }
        assert!(Page::new(&"a".repeat(300)).is_none());
    }
}
