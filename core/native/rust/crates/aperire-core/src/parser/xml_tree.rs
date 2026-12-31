use quick_xml::Reader;
use quick_xml::events::Event;

#[derive(Debug, Clone)]
pub enum XmlChild {
    Element(XmlNode),
    Text(String),
}

#[derive(Debug, Clone)]
pub struct XmlNode {
    pub raw_name: String,
    pub attrs: Vec<(String, String)>,
    pub children: Vec<XmlChild>,
}

impl XmlNode {
    #[inline]
    pub fn local_name(&self) -> &str {
        self.raw_name
            .rsplit_once(':')
            .map_or(self.raw_name.as_str(), |(_, l)| l)
    }

    pub fn attr(&self, name: &str) -> Option<&str> {
        self.attrs
            .iter()
            .find(|(k, _)| k == name || k.eq_ignore_ascii_case(name))
            .map(|(_, v)| v.as_str())
    }

    pub fn attr_by_local(&self, local: &str) -> Option<&str> {
        if let Some(v) = self.attr(local)
            && !v.is_empty()
        {
            return Some(v);
        }
        for (k, v) in &self.attrs {
            if v.is_empty() {
                continue;
            }
            let k_local = k.rsplit_once(':').map_or(k.as_str(), |(_, l)| l);
            if k_local.eq_ignore_ascii_case(local) {
                return Some(v.as_str());
            }
        }
        None
    }

    pub fn element_children(&self) -> impl Iterator<Item = &XmlNode> {
        self.children.iter().filter_map(|c| match c {
            XmlChild::Element(el) => Some(el),
            XmlChild::Text(_) => None,
        })
    }

    pub fn children_by_local<'a>(&'a self, local: &'a str) -> impl Iterator<Item = &'a XmlNode> {
        self.element_children()
            .filter(move |el| el.local_name().eq_ignore_ascii_case(local))
    }

    pub fn first_child_local(&self, local: &str) -> Option<&XmlNode> {
        self.element_children()
            .find(|el| el.local_name().eq_ignore_ascii_case(local))
    }

    pub fn find_first_local(&self, local: &str) -> Option<&XmlNode> {
        if self.local_name().eq_ignore_ascii_case(local) {
            return Some(self);
        }
        for child in self.element_children() {
            if let Some(found) = child.find_first_local(local) {
                return Some(found);
            }
        }
        None
    }

    pub fn find_all_local<'a>(&'a self, local: &str, out: &mut Vec<&'a XmlNode>) {
        if self.local_name().eq_ignore_ascii_case(local) {
            out.push(self);
        }
        for child in self.element_children() {
            child.find_all_local(local, out);
        }
    }

    pub fn text(&self) -> String {
        let mut out = String::new();
        self.collect_text(&mut out);
        out
    }

    fn collect_text(&self, out: &mut String) {
        for child in &self.children {
            match child {
                XmlChild::Text(t) => out.push_str(t),
                XmlChild::Element(el) => el.collect_text(out),
            }
        }
    }

    pub fn inner_xml(&self) -> String {
        let mut out = String::new();
        for child in &self.children {
            write_xml_child(child, &mut out);
        }
        out
    }
}

fn write_xml_child(child: &XmlChild, out: &mut String) {
    match child {
        XmlChild::Text(t) => {
            for ch in t.chars() {
                match ch {
                    '&' => out.push_str("&amp;"),
                    '<' => out.push_str("&lt;"),
                    '>' => out.push_str("&gt;"),
                    _ => out.push(ch),
                }
            }
        }
        XmlChild::Element(el) => {
            out.push('<');
            out.push_str(&el.raw_name);
            for (k, v) in &el.attrs {
                out.push(' ');
                out.push_str(k);
                out.push_str("=\"");
                for ch in v.chars() {
                    match ch {
                        '&' => out.push_str("&amp;"),
                        '"' => out.push_str("&quot;"),
                        '<' => out.push_str("&lt;"),
                        '>' => out.push_str("&gt;"),
                        _ => out.push(ch),
                    }
                }
                out.push('"');
            }
            out.push('>');
            for c in &el.children {
                write_xml_child(c, out);
            }
            out.push_str("</");
            out.push_str(&el.raw_name);
            out.push('>');
        }
    }
}

/// Lenient streaming XML parser producing a clean tree; ignores DOCTYPE/PI/comments safely.
pub fn parse_xml(xml: &str) -> XmlNode {
    let cleaned = xml.strip_prefix('\u{FEFF}').unwrap_or(xml);
    let mut reader = Reader::from_str(cleaned);
    reader.config_mut().check_end_names = false;
    reader.config_mut().trim_text(false);

    let mut stack: Vec<XmlNode> = vec![XmlNode {
        raw_name: "document".to_owned(),
        attrs: Vec::new(),
        children: Vec::new(),
    }];

    loop {
        match reader.read_event() {
            Ok(Event::Start(e)) => {
                let node = build_xml_node(&e);
                stack.push(node);
            }
            Ok(Event::Empty(e)) => {
                let node = build_xml_node(&e);
                if let Some(parent) = stack.last_mut() {
                    parent.children.push(XmlChild::Element(node));
                }
            }
            Ok(Event::End(e)) => {
                if stack.len() > 1 {
                    let end_name = e.name();
                    let raw = end_name.as_ref();
                    let end_local = raw
                        .iter()
                        .rposition(|&b| b == b':')
                        .map_or(raw, |p| &raw[p + 1..]);
                    let top_matches = stack[stack.len() - 1]
                        .local_name()
                        .as_bytes()
                        .eq_ignore_ascii_case(end_local);
                    let target_len = if top_matches {
                        stack.len() - 1
                    } else {
                        stack[1..]
                            .iter()
                            .rposition(|n| {
                                n.local_name().as_bytes().eq_ignore_ascii_case(end_local)
                            })
                            .map_or(stack.len(), |p| p + 1)
                    };
                    while stack.len() > target_len {
                        let Some(finished) = stack.pop() else {
                            break;
                        };
                        if let Some(parent) = stack.last_mut() {
                            parent.children.push(XmlChild::Element(finished));
                        }
                    }
                }
            }
            Ok(Event::Text(e)) => {
                let raw = e.as_ref();
                if !raw.is_empty()
                    && let Some(parent) = stack.last_mut()
                {
                    match e.unescape() {
                        Ok(c) => parent.children.push(XmlChild::Text(c.into_owned())),
                        Err(_) => parent.children.push(XmlChild::Text(
                            decode_html_entities(&String::from_utf8_lossy(raw)).into_owned(),
                        )),
                    }
                }
            }
            Ok(Event::CData(e)) => {
                if !e.is_empty()
                    && let Some(parent) = stack.last_mut()
                {
                    parent.children.push(XmlChild::Text(
                        String::from_utf8(e.as_ref().to_vec()).unwrap_or_else(|err| {
                            String::from_utf8_lossy(err.as_bytes()).into_owned()
                        }),
                    ));
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }

    while stack.len() > 1 {
        let Some(finished) = stack.pop() else {
            break;
        };
        if let Some(parent) = stack.last_mut() {
            parent.children.push(XmlChild::Element(finished));
        }
    }
    stack.pop().unwrap_or_else(|| XmlNode {
        raw_name: String::new(),
        attrs: Vec::new(),
        children: Vec::new(),
    })
}

fn build_xml_node(e: &quick_xml::events::BytesStart<'_>) -> XmlNode {
    let name_bytes = e.name().as_ref().to_vec();
    let raw_name = String::from_utf8(name_bytes)
        .unwrap_or_else(|err| String::from_utf8_lossy(err.as_bytes()).into_owned());
    let mut attrs = Vec::new();
    for attr in e.attributes().flatten() {
        let key = String::from_utf8(attr.key.as_ref().to_vec())
            .unwrap_or_else(|err| String::from_utf8_lossy(err.as_bytes()).into_owned());
        let val = match attr.unescape_value() {
            Ok(c) => c.into_owned(),
            Err(_) => decode_html_entities(&String::from_utf8_lossy(&attr.value)).into_owned(),
        };
        attrs.push((key, val));
    }
    XmlNode {
        raw_name,
        attrs,
        children: Vec::new(),
    }
}

pub fn decode_html_entities(input: &str) -> std::borrow::Cow<'_, str> {
    if !input.contains('&') {
        return std::borrow::Cow::Borrowed(input);
    }
    let bytes = input.as_bytes();
    let mut out = String::with_capacity(input.len());
    let mut last = 0usize;
    let mut i = 0usize;
    while i < bytes.len() {
        if bytes[i] == b'&' {
            let mut decoded_buf = [0u8; 4];
            let scan_end = (i + 16).min(bytes.len());
            if let Some(semi_rel) = bytes[i + 1..scan_end].iter().position(|&b| b == b';') {
                let entity = &input[i + 1..i + 1 + semi_rel];
                if let Some(rep) = resolve_entity_ref(entity, &mut decoded_buf) {
                    out.push_str(&input[last..i]);
                    out.push_str(rep);
                    i += semi_rel + 2;
                    last = i;
                    continue;
                }
            }
        }
        i += 1;
    }
    if last == 0 {
        return std::borrow::Cow::Borrowed(input);
    }
    out.push_str(&input[last..]);
    std::borrow::Cow::Owned(out)
}

fn resolve_entity_ref<'a>(entity: &str, buf: &'a mut [u8; 4]) -> Option<&'a str> {
    if let Some(num) = entity.strip_prefix('#') {
        let cp = if let Some(hex) = num.strip_prefix('x').or_else(|| num.strip_prefix('X')) {
            u32::from_str_radix(hex, 16).ok()?
        } else {
            num.parse::<u32>().ok()?
        };
        return char::from_u32(cp).map(|c| c.encode_utf8(buf) as &str);
    }
    Some(match entity {
        "amp" => "&",
        "lt" => "<",
        "gt" => ">",
        "quot" => "\"",
        "apos" => "'",
        "nbsp" => "\u{00A0}",
        "ndash" => "\u{2013}",
        "mdash" => "\u{2014}",
        "hellip" => "\u{2026}",
        "lsquo" => "\u{2018}",
        "rsquo" => "\u{2019}",
        "ldquo" => "\u{201C}",
        "rdquo" => "\u{201D}",
        "copy" => "\u{00A9}",
        "reg" => "\u{00AE}",
        "trade" => "\u{2122}",
        _ => return None,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_namespaces_attributes_cdata_and_unclosed_tags() {
        let xml = r#"<?xml version="1.0"?>
            <opf:package xmlns:opf="http://www.idpf.org/2007/opf" version="3.0">
                <opf:metadata>
                    <dc:description><![CDATA[<p>Hello</p>]]></dc:description>
                    <dc:title>Book &amp; Title
                </opf:metadata>
            </opf:package>"#;
        let doc = parse_xml(xml);
        let root = doc.find_first_local("package").expect("root package");
        assert_eq!(root.attr_by_local("version"), Some("3.0"));
        let title = root.find_first_local("title").expect("title");
        assert_eq!(title.text().trim(), "Book & Title");
        let desc = root.find_first_local("description").expect("desc");
        assert_eq!(desc.text(), "<p>Hello</p>");
    }
}
