package com.example.datn_meta.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.*;

@Service
public class LocationServiceKeyedJson {

    private final ObjectMapper om = new ObjectMapper();

    @Getter
    private List<Simple> provinces = new ArrayList<>();
    private Map<String, List<Simple>> wardsByProvince = new HashMap<>();
    private Map<String, Resolved> wardIndex = new HashMap<>();

    public record Simple(String code, String name) {}
    public record Resolved(String wardCode, String wardName,
                           String districtCode, String districtName,
                           String provinceCode, String provinceName) {}

    @PostConstruct
    public void load() throws Exception {
        try (InputStream is =
                     new ClassPathResource("/static/hanhchinh/vn-keyed.json").getInputStream()) {

            ObjectNode root = (ObjectNode) om.readTree(is);

            List<Simple> pList = new ArrayList<>();
            Map<String, List<Simple>> wByP = new HashMap<>();
            Map<String, Resolved> wIdx = new HashMap<>();

            var provincesIt = root.fields();
            while (provincesIt.hasNext()) {
                var pEntry = provincesIt.next();
                String pCode = pEntry.getKey();
                ArrayNode pArr = (ArrayNode) pEntry.getValue();

                String pName = pArr.get(0).asText();
                pList.add(new Simple(pCode, pName));

                List<Simple> wardList = new ArrayList<>();
                JsonNode districtsNode = pArr.get(1);
                if (districtsNode != null && districtsNode.isObject()) {
                    var districtsIt = ((ObjectNode) districtsNode).fields();
                    while (districtsIt.hasNext()) {
                        var dEntry = districtsIt.next();
                        String dCode = dEntry.getKey();
                        ArrayNode dArr = (ArrayNode) dEntry.getValue();

                        String dName = dArr.get(0).asText();
                        JsonNode wardsNode = dArr.get(1);

                        if (wardsNode != null && wardsNode.isObject()) {
                            var wardsIt = ((ObjectNode) wardsNode).fields();
                            while (wardsIt.hasNext()) {
                                var wEntry = wardsIt.next();
                                String wCode = wEntry.getKey();
                                JsonNode wVal = wEntry.getValue();
                                String wName;
                                if (wVal.isArray()) {
                                    JsonNode first = wVal.get(0);
                                    wName = first.isArray() ? first.get(0).asText() : first.asText();
                                } else {
                                    wName = wVal.asText();
                                }

                                wardList.add(new Simple(wCode, wName));
                                wIdx.put(wCode, new Resolved(
                                        wCode, wName,
                                        dCode, dName,
                                        pCode, pName
                                ));
                            }
                        }
                    }
                }
                wardList.sort(Comparator.comparing(Simple::name));
                wByP.put(pCode, wardList);
            }

            pList.sort(Comparator.comparing(Simple::name));
            this.provinces = pList;
            this.wardsByProvince = wByP;
            this.wardIndex = wIdx;
        }
    }

    public List<Simple> getAllProvinces() {
        return provinces;
    }
    
    public List<Simple> getWardsByProvince(String provinceCode) {
        return wardsByProvince.getOrDefault(provinceCode, List.of());
    }
    
    public Optional<Resolved> resolveByWardCode(String wardCode) {
        return Optional.ofNullable(wardIndex.get(wardCode));
    }
}

