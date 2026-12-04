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
package org.efaps.pos.config;

import java.io.IOException;

import org.efaps.pos.service.MaintenanceService;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

public class MaintenanceInterceptor
    implements ClientHttpRequestInterceptor
{

    private final MaintenanceService maintenanceService;

    public MaintenanceInterceptor(final MaintenanceService maintenanceService)
    {
        this.maintenanceService = maintenanceService;
    }

    @Override
    public ClientHttpResponse intercept(final HttpRequest request,
                                        final byte[] body,
                                        final ClientHttpRequestExecution execution)
        throws IOException
    {
        final var httpResponse = execution.execute(request, body);
        if (httpResponse.getHeaders().containsHeader("X-MaintenanceMode")) {
            System.out.println("MaintenanceMode!!!!!!!!!!!");
            maintenanceService.activate();
        }
        return httpResponse;
    }

}
