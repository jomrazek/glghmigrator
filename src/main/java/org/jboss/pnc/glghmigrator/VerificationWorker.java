package org.jboss.pnc.glghmigrator;

import org.apache.commons.io.FileUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevObject;
import org.eclipse.jgit.revwalk.RevTag;
import org.eclipse.jgit.revwalk.RevWalk;
import org.jboss.pnc.glghmigrator.gh.Github;
import org.jboss.pnc.glghmigrator.utis.Repository;
import org.jboss.pnc.glghmigrator.utis.Utils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.jboss.pnc.glghmigrator.Verifier.getAndRemoveRepository;

public class VerificationWorker implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(VerificationWorker.class);

    private Utils utils;
    private Github github;

    public VerificationWorker(Github github) {
        utils = new Utils();
        this.github = github;
    }

    @Override
    public void run() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                Repository repository = getAndRemoveRepository();
                if (repository == null) {
                    break;
                }

                boolean commitsS = false;
                boolean branchesS = false;
                boolean tagsS = false;

                Git gitGL = utils.cloneGLWithGitProcess(repository.getGlRepo(), "./tmp/gl/" + repository.getGlRepo().getPathWithNamespace(), true);
                Git gitGH = utils.cloneGHWithGitProcess(repository.getGhRepo().getHtmlUrl().toString(), "./tmp/gh/" + repository.getGlRepo().getPathWithNamespace(), github.getGhLogin(), github.getGhToken(), 0);

                boolean migrated = isRepoMigratedOK(repository, gitGL, gitGH);
                int retries = 0;
                while (!migrated && retries < 5) {
                    try {
                        log.info("Repo {} pushing differences to github, retry: {}", repository.getGlRepo().getPathWithNamespace(), retries);
                        if(retries < 1) {
                            github.pushToGithub(gitGL, repository.getGhRepo().getHtmlUrl());
                        } else {
                            github.pushToGithubSeq(gitGL, gitGH, repository.getGhRepo().getHtmlUrl());
                        }
                        FileUtils.deleteDirectory(new File("./tmp/gh/" + repository.getGlRepo().getPathWithNamespace()));
                        gitGH = utils.cloneGHWithGitProcess(repository.getGhRepo().getHtmlUrl().toString(), "./tmp/gh/" + repository.getGlRepo().getPathWithNamespace(), github.getGhLogin(), github.getGhToken(), 0);
                        migrated = isRepoMigratedOK(repository, gitGL, gitGH);
                        if (retries == 4) {
                            log.error("Can't migrate this repo correctly!!! : {}", repository.getGlRepo().getPathWithNamespace());
                        }
                        retries++;
                    }catch(Exception e) {
                        retries++;
                        log.error("Error during verification re-push for repository: {} \n error: {} ", repository.getGlRepo().getPathWithNamespace(), Arrays.toString(e.getStackTrace()));
                    }
                }

                FileUtils.deleteDirectory(new File("./tmp/gl/" + repository.getGlRepo().getPathWithNamespace()));
                FileUtils.deleteDirectory(new File("./tmp/gh/" + repository.getGlRepo().getPathWithNamespace()));
            } catch (Exception e) {
                log.error("Verification error: {}", Arrays.toString(e.getStackTrace()));
            }

        }
    }

    private boolean isRepoMigratedOK(Repository repository, Git gitGL, Git gitGH) {
        if(new Utils().isRepoEmpty(gitGL) && new Utils().isRepoEmpty(gitGH)) {
            log.info("Repo {} is empty", repository.getGlRepo().getPathWithNamespace());
            return true;
        } else {
            try {
                boolean commitsOK = false;
                boolean branchesOK = false;
                boolean tagsOK = false;
                log.info("{} repo commits: GH: {} , GL: {}", repository.getGlRepo().getPathWithNamespace(), countAllCommits(gitGH), countAllCommits(gitGL));
                log.info("{} repo branches: GH: {} , GL: {}", repository.getGlRepo().getPathWithNamespace(), gitGH.branchList().call().size(), gitGL.branchList().call().size());
                log.info("{} repo tags: GH: {} , GL: {}", repository.getGlRepo().getPathWithNamespace(), gitGH.tagList().call().size(), gitGL.tagList().call().size());
                if (countAllCommits(gitGH) == countAllCommits(gitGL)) {
                    commitsOK = true;
                } else {
                    log.warn("REPOS HAVE DIFFERENT AMOUNT OF COMMITS!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!");
                }
                if (gitGH.branchList().call().size() == gitGL.branchList().call().size()) {
                    branchesOK = true;
                } else {
                    log.warn("REPO HAVE DIFFERENT AMOUNT OF BRANCHES!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!");
                }
                if (gitGH.tagList().call().size() == gitGL.tagList().call().size()) {
                    tagsOK = true;
                } else {
                    log.warn("REPO HAVE DIFFERENT AMOUNT OF BRANCHES!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!");
                }


                Map<String, Ref> refsGL = gitGL.getRepository().getAllRefs();
                Map<String, Ref> refsGH = gitGH.getRepository().getAllRefs();

                log.debug("--------------------------GL-------------------");
                refsGL.forEach((key, value) -> {
                    log.debug("{}: {}", key, value);
                });
                log.debug("--------------------------GH-------------------");

                refsGH.forEach((key, value) -> {
                    log.debug("{}: {}", key, value);
                });

                log.debug("-----------------------------------------------------------------\n\n");

                if (commitsOK && branchesOK && tagsOK) {
                    log.info("Repo {} compared OK", repository.getGlRepo().getPathWithNamespace());
                    return true;
                }

            } catch (GitAPIException e) {
                log.error("Error during repo comparison: {} ", e.getMessage());
            }
        }
        log.error("Repo {} compared NOOK", repository.getGlRepo().getPathWithNamespace());
        return false;
    }

    private long countAllCommits(Git git) {
        org.eclipse.jgit.lib.Repository repo = git.getRepository();
        try (RevWalk walk = new RevWalk(repo)) {

            List<Ref> branches =
                    repo.getRefDatabase().getRefsByPrefix(Constants.R_HEADS);

            for (Ref ref : branches) {
                ObjectId id = ref.getObjectId();
                if (id == null) continue;

                walk.markStart(walk.parseCommit(id));
            }

            List<Ref> tags =
                    repo.getRefDatabase().getRefsByPrefix(Constants.R_TAGS);

            for (Ref ref : tags) {
                ObjectId id = ref.getObjectId();
                if (id == null) continue;

                RevObject obj = walk.parseAny(id);

                // Peel annotated tags
                while (obj instanceof RevTag) {
                    obj = walk.parseAny(((RevTag) obj).getObject());
                }

                if (obj instanceof RevCommit) {
                    walk.markStart((RevCommit) obj);
                }
            }

            int count = 0;
            for (RevCommit ignored : walk) {
                count++;
            }
            return count;
        } catch (Exception e) {
            log.error("Can't count commits for repo: {}, \n error: {}", git.getRepository().getIdentifier(), e.getMessage());
            return 0;
        }
    }

    //counting also gerrit /refs/meta/config - causing problems
    private long countAllAllCommits(Git git) {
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

}
