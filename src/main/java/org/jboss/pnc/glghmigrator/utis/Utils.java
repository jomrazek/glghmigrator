package org.jboss.pnc.glghmigrator.utis;

import org.apache.commons.io.FileUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.gitlab4j.api.models.Project;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static org.jboss.pnc.glghmigrator.Migrator.addToLongCloneProjects;

public class Utils {

    private static final Logger log = LoggerFactory.getLogger(Utils.class);

    public Git cloneGLWithGitProcess(Project project, String folderName, boolean longClone) {
        Process process = startCloningProcess(project.getSshUrlToRepo(),folderName);
        boolean finished = false;
        try {
            if (longClone) {
                finished = process.waitFor(3, TimeUnit.HOURS);
            } else {
                finished = process.waitFor(2, TimeUnit.MINUTES);
            }
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        if (!finished) {
            process.destroyForcibly();
            log.warn("Thread run for more than 3 minutes");
            File folder = new File(folderName);
            if (folder.exists()) {
                try {
                    FileUtils.deleteDirectory(folder);
                } catch (IOException ex) {
                    log.error("Cannot delete folder {}", ex.getMessage());
                }
            }
            log.info("Putting project {} into long clone. ", project.getPathWithNamespace());
            if (!longClone) {
                addToLongCloneProjects(project);
            } else {
                log.error("Cannot clone project: {}", project.getHttpUrlToRepo());
            }
        } else {
            return loadGitRepo(folderName);
        }
        return null;
    }

    public Git cloneGHWithGitProcess(String url,String folderName,String ghUserName, String ghToken, int failrate) {
        if (failrate < 6) {
            log.info("Cloning: {}", url);
            try {
                return cloneWithJgit(url, folderName, ghUserName, ghToken);
            } catch (GitAPIException e) {
                log.error(e.getMessage());
                cloneGHWithGitProcess(url, folderName, ghUserName, ghToken, failrate + 1);
            }
        } else {
            log.error("Cannot clone repo: {}, retried {} times", url, failrate);
        }
        return null;
    }

    private Git loadGitRepo(String folderName) {
            Git git = null;
            try {
                git = Git.open(new File(folderName));
            } catch (IOException e) {
                log.error("Cannot open git repository {} ... {}", folderName, e.getMessage());
            }
            return git;
    }

    private Process startCloningProcess(String repoUrl, String folderName) {
        log.debug("Starting clone process: {}", repoUrl);
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("git", "clone", "--mirror",repoUrl, folderName);
            process = pb.start();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return process;
    }


    /**
     * Initial clone method with jgit
     *
     * @param folderName
     * @return
     * @throws GitAPIException
     */
    public Git cloneWithJgit(String url, String folderName, String username, String token) throws GitAPIException {
        Git git = Git.cloneRepository().setURI(url).setMirror(true).setDirectory(new File(folderName)).setCredentialsProvider(new UsernamePasswordCredentialsProvider(username,token)).call();
        return git;
    }

    public boolean isRepoEmpty( Git git) {
        try {
            if (git.getRepository().resolve("HEAD") != null) {
                log.debug("Repo {} not empty.", git.getRepository().getIdentifier());
                return false;
            }
        } catch (IOException e) {
            log.debug("Failed to resolve HEAD, continuing {}", e.getMessage());
        }
        boolean isEmpty = true;
        int branchCount = 0;
        int tagCount = 0;
        log.debug("Checking commits,branch,tags. On repo {}", git.getRepository().getIdentifier());
        try {
            log.debug("Repo {} getting branches", git.getRepository().getIdentifier());
            branchCount = git.branchList().call().size();
            log.debug("Repo {} getting tags", git.getRepository().getIdentifier());
            tagCount = git.tagList().call().size();
        } catch (GitAPIException e) {
            throw new RuntimeException(e);
        }
        if (tagCount > 0 || branchCount > 0) {
            isEmpty = false;
        }
        log.debug("Repo {} is empty: {}. Tags: {}. Branches: {}", git.getRepository().getIdentifier(), isEmpty, tagCount, branchCount);
        return isEmpty;
    }
}
