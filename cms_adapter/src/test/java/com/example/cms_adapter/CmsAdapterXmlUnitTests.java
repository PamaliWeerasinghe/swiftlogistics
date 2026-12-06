package com.example.cms_adapter;

import com.example.cms_adapter.dto.OrderDTO;
import com.example.cms_adapter.listener.CmsAdapterListener;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CmsAdapterXmlUnitTests {

    @Test
    void convertsAndEscapesSoapFields() {
        OrderDTO order = new OrderDTO("ORD<&\"", "CLI>'", "No. 10 & <Main> \"Street\"");

        String xml = CmsAdapterListener.convertToSoapXml(order);

        assertTrue(xml.contains("ORD&lt;&amp;&quot;"));
        assertTrue(xml.contains("CLI&gt;&apos;"));
        assertTrue(xml.contains("No. 10 &amp; &lt;Main&gt; &quot;Street&quot;"));
        assertFalse(xml.contains("<ord:Address>No. 10 & <Main>"));
    }
}
