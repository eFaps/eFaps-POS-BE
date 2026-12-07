/*
 * Copyright © 2003 - 2024 The eFaps Team (-)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Copyright 2003 - 2020 The eFaps Team
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.efaps.pos.client;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;
import org.efaps.pos.config.ConfigProperties;
import org.efaps.pos.config.ConfigProperties.EFaps;
import org.efaps.pos.context.Context;
import org.efaps.pos.entity.Identifier;
import org.efaps.pos.sso.SSOClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.client.ClientHttpRequestInitializer;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

public abstract class AbstractRestClient
{
    private static final Logger LOG = LoggerFactory.getLogger(AbstractRestClient.class);

    private final MongoTemplate mongoTemplate;
    private final RestClient restClient;
    private final ConfigProperties config;
    private final SSOClient ssoClient;

    public AbstractRestClient(final RestClient.Builder restClientBuilder,
                              final MongoTemplate mongoTemplate,
                              final ConfigProperties config,
                              final SSOClient ssoClient,
                              final URI baseUrl)
    {
        this.mongoTemplate = mongoTemplate;
        this.config = config;
        this.ssoClient = ssoClient;
        restClient = restClientBuilder
                        .clone()
                        .baseUrl(baseUrl)
                        .requestInitializer(getRequestInitializer())
                        .build();
    }

    protected ClientHttpRequestInitializer getRequestInitializer()
    {
        return request -> {
            request.getHeaders().set("Authorization", getAuthorization());
            if (Context.get().getCompany() != null) {
                request.getHeaders().set("X-CONTEXT-COMPANY", Context.get().getCompany().getKey());
            }
        };
    }

    protected String getAuthorization()
    {
        String auth = "";
        if (getConfig().getSso() != null && StringUtils.isNotEmpty(getConfig().getSso().getUrl())) {
            auth = "Bearer " + getSSOClient().getToken();
        } else if (config.getAuth() != null) {
            auth = "Basic " + Base64.getEncoder().encodeToString((getConfig().getAuth().getUser() + ":" + getConfig()
                            .getAuth().getPassword()).getBytes(StandardCharsets.UTF_8));
        }
        return auth;
    }

    public RestClient getRestClient()
    {
        return restClient;
    }

    public ConfigProperties getConfig()
    {
        return config;
    }

    public SSOClient getSSOClient()
    {
        return ssoClient;
    }

    public Function<UriBuilder, URI> uriBuilder(final String path)
    {
        return uriBuilder(path, null, new HashMap<>());
    }

    public Function<UriBuilder, URI> uriBuilder(final String path,
                                                final MultiValueMap<String, String> params)
    {
        return uriBuilder(path, params, new HashMap<>());
    }

    public Function<UriBuilder, URI> uriBuilder(final String path,
                                                final Map<String, Object> uriVariables)
    {
        return uriBuilder(path, null, uriVariables);
    }

    public Function<UriBuilder, URI> uriBuilder(final String path,
                                                final MultiValueMap<String, String> params,
                                                final Map<String, Object> uriVariables)
    {
        uriVariables.put("identifier", getIdentifier());
        return uriBuilder -> uriBuilder
                        .path(path)
                        .queryParams(params)
                        .build(uriVariables);
    }

    protected EFaps getEFapsConfig()
    {
        return getConfig().getEFaps();
    }

    public String getIdentifier()
    {
        String ret = null;
        final Identifier identifier = mongoTemplate.findById(Identifier.KEY, Identifier.class);
        if (identifier == null) {
            try {
                final UriComponents uriComp = UriComponentsBuilder.fromUri(getEFapsConfig().getBaseUrl())
                                .path(getEFapsConfig().getBackendPath())
                                .path("/identifier")
                                .build();

                final String ident = getRestClient().get().uri(uriComp.toUri()).retrieve().body(String.class);
                if (!ident.contains("deactivated")) {
                    ret = ident;
                    final Identifier newIdentifier = new Identifier()
                                    .setId(Identifier.KEY)
                                    .setCreated(LocalDateTime.now())
                                    .setIdentifier(ident);
                    mongoTemplate.save(newIdentifier);
                }
            } catch (final RestClientException e) {
                LOG.error("Catched error during retrieval of identifier", e);
            }
        } else {
            ret = identifier.getIdentifier();
        }
        return ret;
    }

    protected MongoTemplate getMongoTemplate()
    {
        return mongoTemplate;
    }
}
