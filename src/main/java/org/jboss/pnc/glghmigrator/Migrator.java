package org.jboss.pnc.glghmigrator;

import org.apache.commons.io.FileUtils;
import org.gitlab4j.api.models.Project;
import org.jboss.pnc.glghmigrator.gh.Github;
import org.jboss.pnc.glghmigrator.gl.Gitlab;
import org.jboss.pnc.glghmigrator.utis.Repository;
import org.kohsuke.github.GHRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public final class Migrator {

    static final List<Project> projects = new ArrayList<>();
    static final List<Project> longCloneProjects = new ArrayList<>();
    static final AtomicInteger processedProjectsCounter = new AtomicInteger(0);
    static final List<Repository> migratedRepos = new ArrayList<>();

    private static final Logger log = LoggerFactory.getLogger(Migrator.class);

    public void migrate(Gitlab gitlab, Github github, int numThreads) {
        log.info("Migration started");
        try {
            projects.addAll(gitlab.getGLProjects(gitlab.getGroupId()));
            ExecutorService executorService = Executors.newFixedThreadPool(numThreads);
            for (int i = 0; i < numThreads; i++) {
                executorService.submit(new MigrationWorker(gitlab, github, false));
            }

            executorService.shutdown();
            executorService.awaitTermination(1, TimeUnit.DAYS);

            processLongCloneProjects(gitlab, github);

            cleanup();

            migratedRepos.forEach(repo -> {
                if(repo.getGhRepo() == null) {
                    log.error("GHRepo is null for repository: {}", repo.getGlRepo().getHttpUrlToRepo());
                }
            });


            migratedRepos.stream().forEach(repo -> {
                log.error("Repo id {}", repo.getId());
                log.error("GL: {}", repo.getGlRepo().getHttpUrlToRepo());
                log.error("GH: {}", repo.getGhRepo().getHtmlUrl().toString());
            });
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }

        log.info("Migration end.");

    }

    private void processLongCloneProjects(Gitlab gitlab, Github github) throws InterruptedException {
        log.warn("{} projects moved to long clone repositories.", longCloneProjects.size());
        log.warn("Long clone repos:");
        longCloneProjects.forEach(project -> {
            log.info(project.getHttpUrlToRepo());
        });

        if (!projects.isEmpty()) {
            log.error("Projects are not empty");
        } else {
            projects.addAll(longCloneProjects);
        }
        ExecutorService executorService = Executors.newFixedThreadPool(1);
        executorService.submit(new MigrationWorker(gitlab, github, true));

        executorService.shutdown();
        executorService.awaitTermination(1, TimeUnit.DAYS);

    }

    private void cleanup() throws IOException {
        log.debug("Removing ./tmp/");
        File file = new File("./tmp/");
        FileUtils.deleteDirectory(file);
    }

    /**
     * Get project from list of all projects. Synchronized for multithread run.
     *
     * @return
     */
    public static Project getAndRemove() {
        synchronized (projects) {
            try {
                Project project = projects.remove(0);
                addRepoToMigratedRepos(project,null,true);
                processedProjectsCounter.incrementAndGet();
                log.info("Processing project: {}", processedProjectsCounter.get());
                return project;
            } catch (IndexOutOfBoundsException e) {
                log.info("No more projects to process in this thread.");
            } catch (Exception e) {
                log.error("Get project error: {}", e.getMessage());
            }
            return null;
        }
    }

    public static void addToLongCloneProjects(Project project) {
        synchronized (longCloneProjects) {
            longCloneProjects.add(project);
        }
    }

    public static void addRepoToMigratedRepos(Project project, GHRepository ghRepo, boolean GLadd) {
        if (GLadd) {
            synchronized (migratedRepos) {
                migratedRepos.add(new Repository(project));
            }
        }else {
            log.warn("adding gh repo for project: {} - {}", project.getHttpUrlToRepo(), ghRepo.getHtmlUrl().toString());
            synchronized (migratedRepos) {
                Repository repo = migratedRepos.stream().filter(r -> (r.getId() == project.getId())).collect(Collectors.collectingAndThen(Collectors.toList(), list -> {
                    if (list.size() > 1) {
                        throw new RuntimeException("More than one repository found for project: " + project.getId());
                    }
                    return list.get(0);
                }));
                repo.setGhRepo(ghRepo);
            }
        }
    }
}

