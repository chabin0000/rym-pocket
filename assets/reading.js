((underline) => {
    const supportedHosts = ['rateyourmusic.com', 'www.rateyourmusic.com'];
    if (location.protocol !== 'https:' || !supportedHosts.includes(location.hostname)
            || !document.getElementById('page_body')) return;

    const viewport = document.querySelector('meta[name="viewport"]');
    if (viewport) {
        const options = viewport.content.split(/[,;]/).filter(option =>
            !/^\s*(user-scalable|maximum-scale)\s*=/i.test(option));
        viewport.content = options.join(', ');
    }

    let style = document.getElementById('rym-pocket-reading');
    if (!style) {
        style = document.createElement('style');
        style.id = 'rym-pocket-reading';
        document.head.append(style);
    }
    style.textContent = `
    ins.adsbygoogle, [id^="google_ads_iframe_"], [id^="div-gpt-ad-"],
    .adthrive-ad, iframe[src*=".doubleclick.net/"] {
        display: none !important;
    }
    :focus-visible {
        outline: 3px solid #0077cc !important;
        outline-offset: 2px !important;
        box-shadow: 0 0 0 5px #fff !important;
    }` + (underline ? `
        #page_body a[href] {
            text-decoration-line: underline !important;
            text-underline-offset: .14em;
        }` : '');

    // Use the site's existing wording for otherwise unnamed header controls.
    const controls = document.querySelectorAll(
        '#page_header input[placeholder], #page_header [title], #mobile_header_menu [title]');
    for (const control of controls) {
        if (!control.matches('a[href], button, input, [role="button"]')
                || control.hasAttribute('aria-label') || control.hasAttribute('aria-labelledby')
                || control.textContent.trim() || control.querySelector('img[alt]')
                || control.labels?.length) continue;
        const name = (control.title || control.getAttribute('placeholder') || '').trim();
        if (name) control.setAttribute('aria-label', name);
    }
})
