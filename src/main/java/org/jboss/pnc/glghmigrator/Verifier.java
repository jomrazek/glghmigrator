package org.jboss.pnc.glghmigrator;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jboss.pnc.glghmigrator.gh.Github;
import org.jboss.pnc.glghmigrator.utis.Repository;
import org.jboss.pnc.glghmigrator.utis.Utils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class Verifier {

    private static final Logger log = LoggerFactory.getLogger(Verifier.class);

    static final List<Repository> migratedRepos = new ArrayList<>();

    Utils utils = new Utils();

    public void verify(List<org.jboss.pnc.glghmigrator.utis.Repository> repositories, Github github, int numThreads) {
        saveToCSV(repositories);
        log.info("Verification started");
        try {
            migratedRepos.addAll(repositories);

            ExecutorService executorService = Executors.newFixedThreadPool(numThreads);
            for (int i = 0; i < numThreads; i++) {
                executorService.submit(new VerificationWorker(github));
            }

            executorService.shutdown();
            executorService.awaitTermination(1, TimeUnit.DAYS);

        }catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        log.info("Verification ended");
    }

    public long countAllCommits(Git git) {
        try {
            Set<ObjectId> seen = new HashSet<>();

            try (RevWalk walk = new RevWalk(git.getRepository())) {

                for (Ref ref : git.getRepository().getAllRefs().values()) {
                    ObjectId id = ref.getObjectId();
                    if (id == null) continue;

                    walk.markStart(walk.parseCommit(id));
                }

                for (RevCommit commit : walk) {
                    seen.add(commit.getId());
                }
            }

            return seen.size();
        } catch (Exception e) {
            log.error("Can't count commits for repo: {}, \n error: {}", git.getRepository().getIdentifier(), e.getMessage());
            return 0;
        }
    }

    public static Repository getAndRemoveRepository() {
        synchronized (migratedRepos) {
            try {
                Repository repo = migratedRepos.remove(0);
                log.info("Processing repo: {}", repo.getGlRepo().getHttpUrlToRepo());
                return repo;
            } catch (IndexOutOfBoundsException e) {
                log.info("No more repositories to process in this thread.");
            } catch (Exception e) {
                log.error("Get repo error: {}", e.getMessage());
            }
            return null;
        }
    }

    private void saveToCSV(List<org.jboss.pnc.glghmigrator.utis.Repository> repositories) {
        File csvOutputFile = new File("./log/csv-output.csv");
        try (PrintWriter pw = new PrintWriter(csvOutputFile)) {
            for (org.jboss.pnc.glghmigrator.utis.Repository repository : repositories) {
                pw.println(repository.getGlRepo().getHttpUrlToRepo() + "," + repository.getGhRepo().getHtmlUrl().toString());
            }
        } catch (FileNotFoundException e) {
            throw new RuntimeException(e);
        }
    }
}
