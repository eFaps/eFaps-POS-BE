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
package org.efaps.pos.service;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicBoolean;

import org.efaps.pos.client.EFapsClient;
import org.efaps.pos.entity.SyncInfo;
import org.efaps.pos.pojo.StashId;
import org.quartz.JobBuilder;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.SimpleScheduleBuilder;
import org.quartz.TriggerBuilder;
import org.quartz.impl.matchers.GroupMatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.scheduling.quartz.QuartzJobBean;
import org.springframework.stereotype.Service;

@Service
public class MaintenanceService
{

    public static AtomicBoolean ACTIVE = new AtomicBoolean(false);

    private static final Logger LOG = LoggerFactory.getLogger(MaintenanceService.class);

    private final MongoTemplate mongoTemplate;
    private final Scheduler scheduler;
    private final EFapsClient eFapsClient;

    public MaintenanceService(final MongoTemplate mongoTemplate,
                              @Lazy Scheduler scheduler,
                              @Lazy EFapsClient eFapsClient)
    {
        this.mongoTemplate = mongoTemplate;
        this.scheduler = scheduler;
        this.eFapsClient = eFapsClient;
    }

    public void onStartUp()
    {
        final var syncInfo = mongoTemplate.findById(StashId.MAINTENANCEMODE.getKey(), SyncInfo.class);
        if (syncInfo == null) {
            deactivate();
        } else {
            activate();
        }
        try {
            if (!scheduler.isStarted()) {
                scheduler.start();
            }
        } catch (final SchedulerException e) {
            LOG.error("Catched", e);
        }
    }

    public void activate()
    {
        if (!ACTIVE.get()) {
            ACTIVE.set(true);
            persisteMode();
            try {
                for (final String groupName : scheduler.getJobGroupNames()) {
                    for (final var jobKey : scheduler.getJobKeys(GroupMatcher.jobGroupEquals(groupName))) {
                        LOG.info("pausing job: {}", jobKey);
                        scheduler.pauseJob(jobKey);
                    }
                }
                final var job = JobBuilder.newJob(MaintenanceJob.class)
                                .withIdentity("maintenance", "maintenance")
                                .build();
                final var trigger = TriggerBuilder.newTrigger()
                                .forJob(job)
                                .withSchedule(SimpleScheduleBuilder.repeatMinutelyForever())
                                .build();
                scheduler.scheduleJob(job, trigger);
            } catch (final SchedulerException e) {
                LOG.error("Catched", e);
            }
        }
    }

    public void deactivate()
    {
        try {
            for (final var jobKey : scheduler.getJobKeys(GroupMatcher.jobGroupEquals("maintenance"))) {
                LOG.info("removing job: {}", jobKey);
                scheduler.deleteJob(jobKey);
            }
            scheduler.resumeAll();
            cleanPersitence();
            ACTIVE.set(false);
        } catch (final SchedulerException e) {
            LOG.error("Catched", e);
        }
    }

    public void checkRemote()
    {
        final var maintenance = this.eFapsClient.getMaintenance();
        for (final var instruction : maintenance.getInstructions()) {
            switch (instruction) {
                case MAINTENANCE_OFF -> deactivate();
                default -> throw new IllegalArgumentException("Unexpected value: " + instruction);
            }
        }
    }

    private void persisteMode()
    {
        var syncInfo = mongoTemplate.findById(StashId.MAINTENANCEMODE.getKey(), SyncInfo.class);
        if (syncInfo == null) {
            syncInfo = new SyncInfo();
            syncInfo.setId(StashId.MAINTENANCEMODE.getKey());
        }
        syncInfo.setLastSync(LocalDateTime.now());
        mongoTemplate.save(syncInfo);
    }

    private void cleanPersitence()
    {
        final var syncInfo = mongoTemplate.findById(StashId.MAINTENANCEMODE.getKey(), SyncInfo.class);
        if (syncInfo != null) {
            mongoTemplate.remove(syncInfo);
        }

    }

    public static class MaintenanceJob
        extends QuartzJobBean
    {

        private final MaintenanceService maintenanceService;

        public MaintenanceJob(MaintenanceService maintenanceService)
        {
            this.maintenanceService = maintenanceService;
        }

        @Override
        protected void executeInternal(JobExecutionContext context)
            throws JobExecutionException
        {
            maintenanceService.checkRemote();
        }
    }
}
